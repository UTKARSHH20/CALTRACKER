import { describe, expect, it } from 'vitest';
import { InMemoryTransport, MemorySyncStore, SyncEngine, restoreEngine, syncOnce } from '..';

/**
 * The engine end to end over the transport interface, with the in-memory stand-in for the server.
 * These are the situations that actually break a sync feature: two devices editing the same
 * record while offline, a delete racing an edit, a device that has been away for a while, and a
 * brand-new device with nothing on it.
 */
function log(id: string, kcal: number, prepStyle = 'standard') {
  return {
    id,
    date: '2026-12-29',
    hour: 9,
    foodId: 'si_masala_dosa',
    name: 'Masala Dosa',
    unitLabel: '1 dosa (180g)',
    quantity: 1,
    prepStyle,
    kcal,
    protein: 6.2,
    carbs: 48,
    fat: 10.2,
    fiber: 3,
    createdAt: 1000
  };
}

describe('sync over the transport interface', () => {
  it('two devices that edited the same record offline converge to one result', async () => {
    const server = new InMemoryTransport();
    const a = SyncEngine.create('device-a');
    const b = SyncEngine.create('device-b');

    a.put('log', 'log-1', log('log-1', 264, 'home'));
    b.put('log', 'log-1', log('log-1', 310, 'standard'));

    await syncOnce(a, server);
    await syncOnce(b, server);
    await syncOnce(a, server);

    expect(b.snapshotJson()).toBe(a.snapshotJson());
    // Equal clocks, so the higher device id wins: device-b's standard dosa.
    expect(a.record('log', 'log-1')?.value).toMatchObject({ kcal: 310, prepStyle: 'standard' });
    expect(a.record('log', 'log-1')?.deviceId).toBe('device-b');
  });

  it('does not resurrect a record deleted on another device by an edit made before it', async () => {
    const server = new InMemoryTransport();
    const a = SyncEngine.create('device-a');
    const b = SyncEngine.create('device-b');

    a.put('log', 'log-1', log('log-1', 310));
    await syncOnce(a, server);
    await syncOnce(b, server);

    // B gets ahead of A, then deletes the log.
    b.put('weight', '2026-12-28', { date: '2026-12-28', weightKg: 71.6 });
    b.put('weight', '2026-12-27', { date: '2026-12-27', weightKg: 71.8 });
    b.remove('log', 'log-1');
    // A, still offline from B's changes, edits the same log.
    a.put('log', 'log-1', log('log-1', 388, 'restaurant'));

    await syncOnce(b, server);
    await syncOnce(a, server);
    await syncOnce(b, server);

    expect(a.record('log', 'log-1')?.deleted).toBe(true);
    expect(b.record('log', 'log-1')?.deleted).toBe(true);
    expect(a.snapshotJson()).toBe(b.snapshotJson());
    // The weights B added on the way are still there on both devices.
    expect(a.snapshot()['weight:2026-12-28']).toMatchObject({ weightKg: 71.6 });
  });

  it('applying the same operations twice through the transport changes nothing', async () => {
    const server = new InMemoryTransport();
    const a = SyncEngine.create('device-a');
    const firstOp = a.put('log', 'log-1', log('log-1', 310));
    const secondOp = a.put('weight', '2026-12-29', { date: '2026-12-29', weightKg: 71.4 });

    const first = await syncOnce(a, server);
    const second = await syncOnce(a, server);

    expect(first.pushed).toBe(2);
    expect(second.pushed).toBe(0);
    expect(second.applied).toBe(0);
    expect(server.storedCount).toBe(2);

    // A server that saw the same push twice (a retry after a dropped response) keeps one copy.
    const retried = await server.push('device-a', [firstOp, secondOp]);
    expect(retried.acceptedOpIds).toEqual([]);
    expect(server.storedCount).toBe(2);

    // And a device that receives the same operations again does not change a record.
    const before = a.snapshotJson();
    expect(a.receiveAll([firstOp, secondOp]).applied).toBe(0);
    expect(a.snapshotJson()).toBe(before);
  });

  it('a device that has been offline catches up from its cursor', async () => {
    const server = new InMemoryTransport();
    const a = SyncEngine.create('device-a');
    const b = SyncEngine.create('device-b');

    for (let i = 1; i <= 20; i += 1) a.put('log', `log-${i}`, log(`log-${i}`, 200 + i));
    const first = await syncOnce(a, server);
    expect(first.pushed).toBe(20);

    const caughtUp = await syncOnce(b, server);
    expect(caughtUp.pulled).toBe(20);
    expect(caughtUp.applied).toBe(20);
    expect(b.snapshotJson()).toBe(a.snapshotJson());
    const cursorAfterCatchUp = b.cursor;
    expect(cursorAfterCatchUp).toBe(20);

    // Five more changes, then the same device syncs again: it pulls only the new ones.
    for (let i = 21; i <= 25; i += 1) a.put('log', `log-${i}`, log(`log-${i}`, 200 + i));
    await syncOnce(a, server);
    const incremental = await syncOnce(b, server);

    expect(incremental.pulled).toBe(5);
    expect(incremental.applied).toBe(5);
    expect(b.cursor).toBe(25);
    expect(b.snapshotJson()).toBe(a.snapshotJson());
  });

  it('a fresh device with no data pulls everything and ends up identical', async () => {
    const server = new InMemoryTransport();
    const a = SyncEngine.create('device-a');
    a.put('log', 'log-1', log('log-1', 310));
    a.put('weight', '2026-12-29', { date: '2026-12-29', weightKg: 71.4 });
    a.put('settings', 'singleton', { themeMode: 'dark', accentColor: 'amber' });
    a.remove('log', 'log-2');
    await syncOnce(a, server);

    const fresh = SyncEngine.create('device-new');
    const result = await syncOnce(fresh, server);

    expect(result.applied).toBe(4);
    expect(fresh.snapshotJson()).toBe(a.snapshotJson());
    expect(fresh.tombstones()).toEqual(a.tombstones());
    expect(fresh.clock).toBeGreaterThanOrEqual(a.clock);
  });

  it('keeps the outbox and the cursor across a restart', async () => {
    const store = new MemorySyncStore();
    const engine = await restoreEngine(store, 'device-a');
    engine.put('log', 'log-1', log('log-1', 310));
    engine.put('log', 'log-2', log('log-2', 156));
    await store.save(engine.toJSON());

    const restored = await restoreEngine(store, 'device-a');
    expect(restored.pendingCount).toBe(2);
    expect(restored.snapshotJson()).toBe(engine.snapshotJson());

    const server = new InMemoryTransport();
    await syncOnce(restored, server);
    await store.save(restored.toJSON());

    const afterRestart = await restoreEngine(store, 'device-a');
    expect(afterRestart.pendingCount).toBe(0);
    expect(afterRestart.cursor).toBe(2);
    expect(afterRestart.snapshotJson()).toBe(engine.snapshotJson());
  });

  it('refuses to load a store that belongs to another device', async () => {
    const store = new MemorySyncStore();
    await store.save(SyncEngine.create('device-a').toJSON());
    await expect(restoreEngine(store, 'device-b')).rejects.toThrow(/belongs to device-a/);
  });
});
