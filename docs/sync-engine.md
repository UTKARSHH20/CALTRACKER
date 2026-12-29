# Cloud sync: the local-first merge engine

This is the half of sync that does not need a server: the engine that turns local edits into
operations, merges operations from other devices, and converges. There is **no backend, no
account, and no network call** in this change. What is here runs fully offline, is tested on both
platforms, and is ready for a transport to be plugged in.

A device with sync switched off never constructs an engine, so its behaviour is exactly what it
was before this existed.

## Where it lives

| | Web | Android |
| --- | --- | --- |
| Engine (merge rules) | `src/sync/engine.ts` | `android/.../sync/SyncEngine.kt` |
| Operation and state types | `src/sync/types.ts` | `android/.../sync/SyncTypes.kt` |
| Transport interface + mock | `src/sync/transport.ts` | `android/.../sync/SyncTransport.kt` |
| Durable store | `src/sync/store.ts` | `android/.../sync/SyncStore.kt` |
| App record mapping | `src/sync/records.ts` | `android/.../sync/SyncRecords.kt` |
| Stable JSON | `src/sync/json.ts` | `android/.../sync/SyncJson.kt` |
| Tests | `src/sync/__tests__/` | `android/app/src/test/.../sync/` |
| Shared merge cases | `shared/sync-merge-cases.json` | same file |

The two engines are line-for-line equivalents. `shared/sync-merge-cases.json` is the contract
between them: both test suites replay the same operations and must reach the same records, so a
rule change that only lands on one platform fails the other platform's tests.

## Records

A sync record is one item of app data, addressed by `kind` and `key`:

| kind | key | value |
| --- | --- | --- |
| `log` | log entry id | the `LogEntry` the app already stores |
| `dayMeta` | date | the day's status, water, steps, burn |
| `weight` | date | the weight entry |
| `customFood` | food id | a food the user added |
| `recipe` | recipe id | a saved recipe |
| `plan` | `singleton` | the plan config |
| `settings` | `singleton` | app settings |

The record body is the same object the app already keeps and the backup already writes. Sync does
not change the backup format: a restored backup and a pulled record are the same shape.

## Operations

Every change becomes one operation:

```json
{
  "opId": "device-a:7",
  "deviceId": "device-a",
  "seq": 7,
  "clock": 12,
  "kind": "log",
  "key": "log-1",
  "type": "put",
  "value": { "id": "log-1", "kcal": 310, "...": "the whole record" },
  "at": 1767045600000
}
```

- `opId` is `deviceId:seq`, unique across every device. Seeing it twice is a no-op.
- `clock` is a Lamport counter: the device's own changes increment it, and receiving an operation
  moves it to `max(local, received)` so the next local change is causally after everything seen.
- `at` is wall-clock time for display only. It never decides anything: phone clocks disagree.

## The merge rule

For each record the engine keeps the version of the operation that last touched it. A version is
`(clock, deviceId)`, and the newer version is:

1. the one with the higher `clock`; or
2. if the clocks are equal, the one whose `deviceId` sorts later (UTF-16 code unit order).

That is a total order over versions, so **the same set of operations always produces the same
records, whatever order they arrive in, and however many times they are delivered.** No
last-arrival-wins, no "the device that synced last overwrites the other".

Consequences, all covered by tests:

- Two devices edit the same log while offline. One wins by the rule; both end on the same numbers.
- The same operation replayed (retried push, re-fetched page) changes nothing.
- A delete is a tombstone: a `put` with `type: "delete"` that carries a version like any other
  operation. An older edit from another device cannot resurrect the record, and a device that
  receives the delete before it ever saw the record still ends up with it deleted.
- A newer edit *after* the delete does bring the record back. That is deliberate: the user can
  recreate something they deleted, and a delete is not permanent.
- Records are scoped by `kind`, so a weight and a day's metadata can both use a date as a key.

## Local flow

```
user edits  ->  engine.put(kind, key, value)  ->  record applied locally + op appended to outbox
sync        ->  transport.push(deviceId, outbox)  ->  server accepts, returns accepted ids + cursor
            ->  engine.ack(acceptedIds)           ->  outbox empties
            ->  transport.pull(cursor)            ->  ops from other devices
            ->  engine.receiveAll(ops)            ->  merge, then engine.advanceCursor(newCursor)
```

`syncOnce(engine, transport)` does one round of that. Running it again immediately is harmless.

The engine's whole state (records, tombstones, outbox, cursor, device id, clock) serialises to one
JSON string. On the web it goes to its own IndexedDB database, `openmycaltracker_sync`; on Android
to its own preferences file, `openmycaltracker_sync`. Neither touches the existing
`openmycaltracker_db` / `openmycaltracker_store`, so logs, backups and restores are unaffected.

## Plugging in a real backend

The transport interface is two calls:

```ts
push(deviceId, ops): { acceptedOpIds: string[], cursor: number }
pull(cursor, limit?): { ops: SyncOperation[], cursor: number, hasMore: boolean }
```

A server has to guarantee:

1. **Stable order.** Every accepted operation gets a strictly increasing server sequence number.
   `pull` returns operations in that order, and the cursor is the sequence number of the last one
   returned.
2. **Idempotent push.** An `opId` already stored is not stored again, and is reported as accepted.
   A device that retries after a dropped response must not create a duplicate.
3. **Append-only.** An accepted operation is never rewritten or dropped while any device's cursor
   may still be behind it. Compaction needs a floor: only drop operations below the lowest cursor
   that can still ask.
4. **At-least-once delivery is fine.** Duplicates are harmless; the engine is idempotent. Missing
   operations are not: a page must not skip a sequence number.
5. **Authorisation.** The server decides which account and which records a device may read and
   write. The client never trusts its own local view of who it is.
6. **No re-ordering into meaning.** The server may deliver operations in any order; the engine's
   rule handles it. It must not, however, invent or alter `clock` or `deviceId`.

The rest is ordinary backend work, deliberately not done here: an account in the user's name, an
HTTPS endpoint for those two calls, per-user storage of the operation log, and a device list so a
phone can be unlinked.

## What is not done yet

- **No backend and no account.** Nothing in this change calls the network, and no credentials were
  created.
- **Not wired into the app's write paths yet.** The engine, the stores and the record mapping are
  in place and tested, but no screen calls them: with no server to push to, wiring them would add
  a code path that cannot be exercised. That is the next change, and it is mechanical: call
  `engine.put(...)` next to each existing `db.putLog(...)` / `localStore.saveLogs(...)`.
- **Tombstones are kept forever.** Correct but unbounded. Once a backend exists it should record a
  compaction floor: a tombstone older than every device's cursor can be dropped.
- **Merges are per record, not per field.** Two people editing different fields of the same
  settings record lose one of the edits. Per-record is the right first step for logs, weights and
  days; if settings ever need field-level merge, that is a separate, additive change.
- **No schema version negotiation.** A record body written by a newer app version is stored and
  passed through as-is. Fine while the shape is additive.

## Running the tests

Web:

```bash
npm test          # vitest: src/sync/__tests__/syncMerge.test.ts, syncScenarios.test.ts
```

Android (JVM, no emulator):

```bash
cd android && ./gradlew :app:testDebugUnitTest
```

The Android test reads `shared/sync-merge-cases.json` through the `test` source set's resources
directory, the same way the prep-scaling parity test does.
