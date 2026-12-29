import type { SyncOperation } from './types';
import type { SyncEngine } from './engine';

/**
 * The two calls a real backend has to serve. Nothing else in this file talks to the network.
 *
 * `push`  sends the operations this device made since the last successful push. The server
 *         assigns each new operation a strictly increasing server sequence number, ignores an
 *         operation id it has already accepted, and returns the ids it accepted plus the cursor
 *         it is now at.
 * `pull`  returns every accepted operation whose server sequence number is greater than the
 *         cursor the device sends, in server order, plus the new cursor.
 *
 * `docs/sync-engine.md` lists what the server has to guarantee for the merge to stay
 * deterministic.
 */
export interface PushResult {
  /** Operation ids the server stored. A retry of an already-stored id is not repeated here. */
  acceptedOpIds: string[];
  /** The server cursor after this push. */
  cursor: number;
}

export interface PullResult {
  /** Accepted operations with a server sequence number greater than the requested cursor. */
  ops: SyncOperation[];
  /** Cursor to send next time. Equals the requested cursor when nothing came back. */
  cursor: number;
  /** True when the server has more operations waiting past this page. */
  hasMore: boolean;
}

export interface SyncTransport {
  push(deviceId: string, ops: SyncOperation[]): Promise<PushResult>;
  pull(cursor: number, limit?: number): Promise<PullResult>;
}

export interface SyncSummary {
  pushed: number;
  pulled: number;
  applied: number;
  cursor: number;
}

interface StoredOp {
  serverSeq: number;
  op: SyncOperation;
}

/**
 * The one transport implementation in this change: an in-memory stand-in for the server, used by
 * the tests. It behaves like the real thing must: it dedupes by opId, hands out a monotonic
 * server sequence number, and pages pulls from a cursor.
 */
export class InMemoryTransport implements SyncTransport {
  private readonly log: StoredOp[] = [];
  private readonly accepted = new Set<string>();
  private serverSeq = 0;

  get storedCount(): number {
    return this.log.length;
  }

  async push(_deviceId: string, ops: SyncOperation[]): Promise<PushResult> {
    const acceptedOpIds: string[] = [];
    for (const op of ops) {
      if (this.accepted.has(op.opId)) continue;
      this.accepted.add(op.opId);
      this.serverSeq += 1;
      this.log.push({ serverSeq: this.serverSeq, op: JSON.parse(JSON.stringify(op)) as SyncOperation });
      acceptedOpIds.push(op.opId);
    }
    return { acceptedOpIds, cursor: this.serverSeq };
  }

  async pull(cursor: number, limit = 500): Promise<PullResult> {
    const waiting = this.log.filter((entry) => entry.serverSeq > cursor);
    const page = waiting.slice(0, limit);
    const ops = page.map((entry) => JSON.parse(JSON.stringify(entry.op)) as SyncOperation);
    return {
      ops,
      cursor: page.length > 0 ? page[page.length - 1].serverSeq : cursor,
      hasMore: waiting.length > page.length
    };
  }
}

/**
 * One round of sync: push what is pending, then pull everything past the cursor.
 * Safe to run repeatedly: the engine ignores anything it has already applied.
 */
export async function syncOnce(engine: SyncEngine, transport: SyncTransport): Promise<SyncSummary> {
  const pending = engine.pendingOps();
  let pushed = 0;
  if (pending.length > 0) {
    const result = await transport.push(engine.deviceId, pending);
    pushed = engine.ack(result.acceptedOpIds);
  }

  let pulled = 0;
  let applied = 0;
  for (;;) {
    const page = await transport.pull(engine.cursor);
    pulled += page.ops.length;
    applied += engine.receiveAll(page.ops).applied;
    engine.advanceCursor(page.cursor);
    if (!page.hasMore || page.ops.length === 0) break;
  }

  return { pushed, pulled, applied, cursor: engine.cursor };
}
