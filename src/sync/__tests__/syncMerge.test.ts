import { describe, expect, it } from 'vitest';
import { SyncEngine, canonicalJson, compareVersions } from '..';
import type { SyncOperation } from '../types';
import fixtureJson from '../../../shared/sync-merge-cases.json';

/**
 * The merge rules, pinned by `shared/sync-merge-cases.json`, which the Android unit test
 * (`SyncEngineTest.kt`) reads too. The point is not that this engine agrees with itself: it is
 * that the same operations reach the same records on both platforms, in any arrival order.
 *
 * Each case lists operations that were made offline on different devices, and the records every
 * device must end up with. The cases are replayed in several orders, twice, and from a restored
 * engine, because "converges" means the result cannot depend on how the operations arrived.
 */
interface FixtureOp {
  opId: string;
  deviceId: string;
  seq: number;
  clock: number;
  kind: string;
  key: string;
  type: 'put' | 'delete';
  /** Name of a record in the fixture's `records` map. */
  value?: string;
}

interface FixtureCase {
  name: string;
  why: string;
  ops: FixtureOp[];
  expected: {
    live: Record<string, string>;
    tombstones: string[];
  };
}

const fixture = fixtureJson as unknown as {
  rule: Record<string, string>;
  records: Record<string, unknown>;
  cases: FixtureCase[];
};

function ops(c: FixtureCase): SyncOperation[] {
  return c.ops.map((op) => {
    const out: SyncOperation = {
      opId: op.opId,
      deviceId: op.deviceId,
      seq: op.seq,
      clock: op.clock,
      kind: op.kind,
      key: op.key,
      type: op.type
    };
    if (op.type === 'put') {
      if (!op.value || !(op.value in fixture.records)) {
        throw new Error(`${c.name}: unknown record "${op.value}"`);
      }
      out.value = fixture.records[op.value];
    }
    return out;
  });
}

function expectedSnapshotJson(c: FixtureCase): string {
  const live: Record<string, unknown> = {};
  for (const id of Object.keys(c.expected.live).sort()) {
    const ref = c.expected.live[id];
    if (!(ref in fixture.records)) throw new Error(`${c.name}: unknown record "${ref}"`);
    live[id] = fixture.records[ref];
  }
  return canonicalJson(live);
}

function orders(list: SyncOperation[]): Array<[string, SyncOperation[]]> {
  const byOpId = [...list].sort((a, b) => (a.opId < b.opId ? -1 : a.opId > b.opId ? 1 : 0));
  const byClock = [...list].sort(
    (a, b) => a.clock - b.clock || (a.deviceId < b.deviceId ? -1 : a.deviceId > b.deviceId ? 1 : 0)
  );
  return [
    ['as listed', list],
    ['reversed', [...list].reverse()],
    ['by op id', byOpId],
    ['by clock then device', byClock],
    ['rotated', list.length > 1 ? [...list.slice(1), list[0]] : list]
  ];
}

describe('sync merge rules, shared with Android', () => {
  it('the fixture documents the rule the engine implements', () => {
    expect(fixture.rule.winner).toContain('highest Lamport clock');
    expect(fixture.rule.tieBreak).toContain('deviceId');
    expect(fixture.cases.length).toBeGreaterThanOrEqual(8);
  });

  for (const testCase of fixture.cases) {
    describe(testCase.name, () => {
      it(`reaches the expected records in any arrival order: ${testCase.why}`, () => {
        const list = ops(testCase);
        for (const [label, ordered] of orders(list)) {
          const engine = SyncEngine.create('observer');
          engine.receiveAll(ordered);
          expect({ order: label, snapshot: engine.snapshotJson() }).toEqual({
            order: label,
            snapshot: expectedSnapshotJson(testCase)
          });
          expect({ order: label, tombstones: engine.tombstones() }).toEqual({
            order: label,
            tombstones: testCase.expected.tombstones
          });
        }
      });

      it('is a no-op the second time the same operations arrive', () => {
        const list = ops(testCase);
        const engine = SyncEngine.create('observer');
        engine.receiveAll(list);
        const before = engine.snapshotJson();
        const beforeTombstones = engine.tombstones();

        const replay = engine.receiveAll(list);

        expect(replay.applied).toBe(0);
        expect(engine.snapshotJson()).toBe(before);
        expect(engine.tombstones()).toEqual(beforeTombstones);
      });
    });
  }

  it('compares versions by clock first, then device id', () => {
    expect(compareVersions({ clock: 2, deviceId: 'device-a' }, { clock: 1, deviceId: 'device-z' })).toBe(1);
    expect(compareVersions({ clock: 2, deviceId: 'device-a' }, { clock: 2, deviceId: 'device-b' })).toBe(-1);
    expect(compareVersions({ clock: 2, deviceId: 'device-b' }, { clock: 2, deviceId: 'device-a' })).toBe(1);
    expect(compareVersions({ clock: 2, deviceId: 'device-b' }, { clock: 2, deviceId: 'device-b' })).toBe(0);
  });

  it('keeps a tombstone instead of dropping the record outright', () => {
    const engine = SyncEngine.create('device-a');
    engine.put('log', 'log-1', { id: 'log-1', kcal: 310 });
    engine.remove('log', 'log-1');

    expect(engine.snapshot()).toEqual({});
    expect(engine.tombstones()).toEqual(['log:log-1']);
    expect(engine.record('log', 'log-1')?.deleted).toBe(true);
    expect(engine.record('log', 'log-1')?.value).toBeNull();
  });

  it('lets a delete beat an edit the other device made earlier, even if that edit arrives later', () => {
    const engine = SyncEngine.create('device-c');
    engine.receive({
      opId: 'device-a:1',
      deviceId: 'device-a',
      seq: 1,
      clock: 4,
      kind: 'log',
      key: 'log-1',
      type: 'delete'
    });
    const outcome = engine.receive({
      opId: 'device-b:1',
      deviceId: 'device-b',
      seq: 1,
      clock: 3,
      kind: 'log',
      key: 'log-1',
      type: 'put',
      value: { id: 'log-1', kcal: 264 }
    });

    expect(outcome).toBe('stale');
    expect(engine.snapshot()).toEqual({});
  });

  it('moves its clock past every operation it receives, so the next local change wins', () => {
    const engine = SyncEngine.create('device-a');
    engine.receive({
      opId: 'device-b:9',
      deviceId: 'device-b',
      seq: 9,
      clock: 41,
      kind: 'log',
      key: 'log-1',
      type: 'put',
      value: { id: 'log-1', kcal: 310 }
    });

    expect(engine.clock).toBe(41);
    const local = engine.put('log', 'log-2', { id: 'log-2', kcal: 156 });
    expect(local.clock).toBe(42);
    expect(engine.record('log', 'log-2')?.deviceId).toBe('device-a');
  });

  it('survives being written out and read back', () => {
    const engine = SyncEngine.create('device-a');
    engine.put('log', 'log-1', { id: 'log-1', kcal: 310, prepStyle: 'standard' });
    engine.put('weight', '2026-12-29', { date: '2026-12-29', weightKg: 71.4 });
    engine.remove('log', 'log-2');
    engine.advanceCursor(7);

    const restored = SyncEngine.fromJSON(engine.toJSONString());

    expect(restored.deviceId).toBe('device-a');
    expect(restored.snapshotJson()).toBe(engine.snapshotJson());
    expect(restored.tombstones()).toEqual(engine.tombstones());
    expect(restored.pendingOps()).toEqual(engine.pendingOps());
    expect(restored.cursor).toBe(7);
    expect(restored.clock).toBe(engine.clock);
  });

  it('rejects a malformed operation instead of writing half a record', () => {
    const engine = SyncEngine.create('device-a');
    expect(() => engine.receive({ opId: 'x', deviceId: 'x', seq: 1, clock: 1, kind: 'log', key: 'k', type: 'put' } as SyncOperation)).toThrow(
      /needs a value/
    );
    expect(() =>
      engine.receive({ opId: 'x', deviceId: 'x', seq: 0, clock: 1, kind: 'log', key: 'k', type: 'delete' } as SyncOperation)
    ).toThrow(/seq/);
    expect(engine.snapshot()).toEqual({});
  });
});
