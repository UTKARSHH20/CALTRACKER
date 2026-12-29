/**
 * The wire format of one change, and the shape of the engine's own state.
 *
 * These types are mirrored field for field in
 * `android/app/src/main/java/com/onlynaren/openmycaltracker/sync/SyncTypes.kt`, so an operation
 * produced by one platform means exactly the same thing to the other. `docs/sync-engine.md`
 * describes the merge rule and what a real backend has to guarantee.
 */

export type SyncOpType = 'put' | 'delete';

/** One change to one record, as it travels between devices. */
export interface SyncOperation {
  /** Unique across every device: `${deviceId}:${seq}`. Replaying an opId is a no-op. */
  opId: string;
  /** Stable id for one install, generated once and kept with the engine's state. */
  deviceId: string;
  /** This device's operation counter, starting at 1. */
  seq: number;
  /** Lamport clock at the moment the change was made. Decides the winner. */
  clock: number;
  /** Record kind, e.g. `log`, `weight`, `settings`. */
  kind: string;
  /** Record key inside its kind: a log id, a date, or `singleton`. */
  key: string;
  type: SyncOpType;
  /** The record itself, for a put. Absent on a delete. */
  value?: unknown;
  /** Wall-clock milliseconds, for display only. Never used to order operations. */
  at?: number;
}

/** What the engine keeps for one record, including the version that last touched it. */
export interface RecordState {
  kind: string;
  key: string;
  deleted: boolean;
  value: unknown;
  /** Version of the operation that produced this state. */
  clock: number;
  deviceId: string;
  opId: string;
}

/** Everything the engine has to keep on disk to survive a restart. */
export interface SyncState {
  version: 1;
  deviceId: string;
  /** Highest Lamport clock this device has seen. */
  clock: number;
  /** Last local operation sequence number. */
  seq: number;
  /** Highest server cursor this device has applied. */
  cursor: number;
  /** Record state keyed by `${kind}:${key}`, tombstones included. */
  records: Record<string, RecordState>;
  /** Local operations the server has not accepted yet. */
  outbox: SyncOperation[];
  /** Recently applied operation ids, as a fast path. Correctness does not depend on it. */
  appliedOpIds: string[];
}
