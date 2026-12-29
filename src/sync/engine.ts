import type { RecordState, SyncOperation, SyncState } from './types';
import { canonicalJson } from './json';

/** How many applied operation ids the fast path remembers. */
export const APPLIED_OP_MEMORY = 2048;

/** The map key for one record. Kinds never collide, so a weight and a day's meta can share a date. */
export function recordId(kind: string, key: string): string {
  return `${kind}:${key}`;
}

/**
 * The merge rule, in one place.
 *
 * A record's version is `(clock, deviceId)`. The higher clock wins; with equal clocks the
 * lexicographically greater device id wins. That is a total order over versions, so every device
 * reaches the same state from the same set of operations whatever order they arrive in.
 */
export function compareVersions(
  a: { clock: number; deviceId: string },
  b: { clock: number; deviceId: string }
): number {
  if (a.clock !== b.clock) return a.clock > b.clock ? 1 : -1;
  if (a.deviceId !== b.deviceId) return a.deviceId > b.deviceId ? 1 : -1;
  return 0;
}

export type ReceiveOutcome = 'applied' | 'stale' | 'duplicate';

export interface ReceiveSummary {
  applied: number;
  stale: number;
  duplicate: number;
}

function assertOperation(op: SyncOperation): void {
  if (!op || typeof op !== 'object') throw new Error('sync operation must be an object');
  for (const field of ['opId', 'deviceId', 'kind', 'key', 'type'] as const) {
    if (typeof op[field] !== 'string' || (op[field] as string).length === 0) {
      throw new Error(`sync operation is missing ${field}`);
    }
  }
  if (op.type !== 'put' && op.type !== 'delete') throw new Error(`unknown sync operation type ${op.type}`);
  if (!Number.isInteger(op.seq) || op.seq < 1) throw new Error('sync operation seq must be a positive integer');
  if (!Number.isInteger(op.clock) || op.clock < 0) throw new Error('sync operation clock must be a non-negative integer');
  if (op.type === 'put' && op.value === undefined) throw new Error('a put operation needs a value');
}

function copyValue<T>(value: T): T {
  return JSON.parse(JSON.stringify(value)) as T;
}

/**
 * A local-first merge engine.
 *
 * It owns one device's records, its outbox of changes the server has not accepted yet, and the
 * cursor of what it has already pulled. It never talks to the network itself: `transport.ts` does
 * that, and this class stays pure so both the web and Android apps can run the same rules.
 *
 * A device with sync switched off simply never constructs one, so its behaviour is unchanged.
 */
export class SyncEngine {
  private state: SyncState;

  constructor(state: SyncState) {
    this.state = state;
  }

  static create(deviceId: string): SyncEngine {
    if (!deviceId) throw new Error('a sync engine needs a device id');
    return new SyncEngine({
      version: 1,
      deviceId,
      clock: 0,
      seq: 0,
      cursor: 0,
      records: {},
      outbox: [],
      appliedOpIds: []
    });
  }

  /** Restore from what `toJSONString` wrote. Missing optional fields fall back to empty state. */
  static fromJSON(raw: string | SyncState): SyncEngine {
    const parsed = typeof raw === 'string' ? (JSON.parse(raw) as Partial<SyncState>) : raw;
    if (!parsed || typeof parsed !== 'object' || typeof parsed.deviceId !== 'string' || !parsed.deviceId) {
      throw new Error('sync state is missing its device id');
    }
    return new SyncEngine({
      version: 1,
      deviceId: parsed.deviceId,
      clock: Number(parsed.clock) || 0,
      seq: Number(parsed.seq) || 0,
      cursor: Number(parsed.cursor) || 0,
      records: parsed.records ?? {},
      outbox: parsed.outbox ?? [],
      appliedOpIds: parsed.appliedOpIds ?? []
    });
  }

  get deviceId(): string {
    return this.state.deviceId;
  }

  /** The highest Lamport clock this device has seen. */
  get clock(): number {
    return this.state.clock;
  }

  /** The last server cursor this device has applied. */
  get cursor(): number {
    return this.state.cursor;
  }

  /** Changes made on this device that the server has not accepted yet. */
  pendingOps(): SyncOperation[] {
    return this.state.outbox.map(copyValue);
  }

  get pendingCount(): number {
    return this.state.outbox.length;
  }

  record(kind: string, key: string): RecordState | undefined {
    const found = this.state.records[recordId(kind, key)];
    return found ? copyValue(found) : undefined;
  }

  /** Every record the engine holds, tombstones included. */
  allRecords(): RecordState[] {
    return Object.keys(this.state.records)
      .sort()
      .map((id) => copyValue(this.state.records[id]));
  }

  /** The live records as `kind:key -> value`. Deleted records are left out. */
  snapshot(): Record<string, unknown> {
    const out: Record<string, unknown> = {};
    for (const id of Object.keys(this.state.records).sort()) {
      const record = this.state.records[id];
      if (!record.deleted) out[id] = copyValue(record.value);
    }
    return out;
  }

  /** `snapshot()` as stable JSON, for comparing two devices. */
  snapshotJson(): string {
    return canonicalJson(this.snapshot());
  }

  /** Keys of every record that is currently deleted, sorted. */
  tombstones(): string[] {
    return Object.keys(this.state.records)
      .filter((id) => this.state.records[id].deleted)
      .sort();
  }

  /** Record one local change. It applies immediately and joins the outbox. */
  put(kind: string, key: string, value: unknown): SyncOperation {
    if (value === undefined) throw new Error('a put needs a value');
    return this.applyLocal({ kind, key, type: 'put', value: copyValue(value) });
  }

  /** Record one local delete. The record leaves the snapshot but its tombstone stays. */
  remove(kind: string, key: string): SyncOperation {
    return this.applyLocal({ kind, key, type: 'delete' });
  }

  private applyLocal(change: Pick<SyncOperation, 'kind' | 'key' | 'type' | 'value'>): SyncOperation {
    const clock = this.state.clock + 1;
    const seq = this.state.seq + 1;
    const op: SyncOperation = {
      opId: `${this.state.deviceId}:${seq}`,
      deviceId: this.state.deviceId,
      seq,
      clock,
      kind: change.kind,
      key: change.key,
      type: change.type,
      at: Date.now()
    };
    if (change.type === 'put') op.value = change.value;

    this.state.clock = clock;
    this.state.seq = seq;
    this.state.records[recordId(op.kind, op.key)] = {
      kind: op.kind,
      key: op.key,
      deleted: op.type === 'delete',
      value: op.type === 'put' ? op.value : null,
      clock: op.clock,
      deviceId: op.deviceId,
      opId: op.opId
    };
    this.state.outbox.push(op);
    this.remember(op.opId);
    return copyValue(op);
  }

  /**
   * Apply one operation from another device (or a replayed one). Returns what happened:
   * `applied` when the record changed, `stale` when the operation is older than what is held,
   * `duplicate` when the same operation was already applied.
   */
  receive(op: SyncOperation): ReceiveOutcome {
    assertOperation(op);

    // Our next local change has to be causally after anything we have seen, even a stale op.
    if (op.clock > this.state.clock) this.state.clock = op.clock;

    if (this.state.appliedOpIds.includes(op.opId)) return 'duplicate';

    const id = recordId(op.kind, op.key);
    const current = this.state.records[id];
    if (current && compareVersions(op, current) <= 0) return 'stale';

    this.state.records[id] = {
      kind: op.kind,
      key: op.key,
      deleted: op.type === 'delete',
      value: op.type === 'put' ? copyValue(op.value) : null,
      clock: op.clock,
      deviceId: op.deviceId,
      opId: op.opId
    };
    this.remember(op.opId);
    return 'applied';
  }

  receiveAll(ops: SyncOperation[]): ReceiveSummary {
    const summary: ReceiveSummary = { applied: 0, stale: 0, duplicate: 0 };
    for (const op of ops) summary[this.receive(op)] += 1;
    return summary;
  }

  /** Drop operations the server accepted from the outbox. */
  ack(opIds: string[]): number {
    const accepted = new Set(opIds);
    const before = this.state.outbox.length;
    this.state.outbox = this.state.outbox.filter((op) => !accepted.has(op.opId));
    return before - this.state.outbox.length;
  }

  /** Move the pull cursor forward. Never backwards: a server cannot unsend an operation. */
  advanceCursor(cursor: number): void {
    if (cursor > this.state.cursor) this.state.cursor = cursor;
  }

  toJSON(): SyncState {
    return copyValue(this.state);
  }

  toJSONString(): string {
    return JSON.stringify(this.state);
  }

  private remember(opId: string): void {
    this.state.appliedOpIds.push(opId);
    const overflow = this.state.appliedOpIds.length - APPLIED_OP_MEMORY;
    if (overflow > 0) this.state.appliedOpIds.splice(0, overflow);
  }
}
