package com.onlynaren.openmycaltracker.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The engine end to end over the transport interface, with the in-memory stand-in for the server.
 * The same situations are covered by `src/sync/__tests__/syncScenarios.test.ts`: two devices
 * editing one record while offline, a delete racing an edit, a device that has been away, and a
 * brand-new device with nothing on it.
 */
class SyncScenariosTest {

    private fun log(id: String, kcal: Int, prepStyle: String = "standard"): JSONObject = JSONObject()
        .put("id", id)
        .put("date", "2026-12-29")
        .put("hour", 9)
        .put("foodId", "si_masala_dosa")
        .put("name", "Masala Dosa")
        .put("unitLabel", "1 dosa (180g)")
        .put("quantity", 1)
        .put("prepStyle", prepStyle)
        .put("kcal", kcal)
        .put("protein", 6.2)
        .put("carbs", 48)
        .put("fat", 10.2)
        .put("fiber", 3)
        .put("createdAt", 1000)

    @Test
    fun `two devices that edited the same record offline converge to one result`() {
        val server = InMemoryTransport()
        val a = SyncEngine.create("device-a")
        val b = SyncEngine.create("device-b")

        a.put(SyncRecords.LOG, "log-1", log("log-1", 264, "home"))
        b.put(SyncRecords.LOG, "log-1", log("log-1", 310, "standard"))

        syncOnce(a, server)
        syncOnce(b, server)
        syncOnce(a, server)

        assertEquals(b.snapshotJson(), a.snapshotJson())
        // Equal clocks, so the higher device id wins: device-b's standard dosa.
        assertEquals("device-b", a.record(SyncRecords.LOG, "log-1")?.deviceId)
        assertTrue(a.snapshot()["log:log-1"]!!.contains("\"kcal\":310"))
    }

    @Test
    fun `does not resurrect a record deleted on another device by an edit made before it`() {
        val server = InMemoryTransport()
        val a = SyncEngine.create("device-a")
        val b = SyncEngine.create("device-b")

        a.put(SyncRecords.LOG, "log-1", log("log-1", 310))
        syncOnce(a, server)
        syncOnce(b, server)

        // B gets ahead of A, then deletes the log.
        b.put(SyncRecords.WEIGHT, "2026-12-28", JSONObject().put("date", "2026-12-28").put("weightKg", 71.6))
        b.put(SyncRecords.WEIGHT, "2026-12-27", JSONObject().put("date", "2026-12-27").put("weightKg", 71.8))
        b.delete(SyncRecords.LOG, "log-1")
        // A, still offline from B's changes, edits the same log.
        a.put(SyncRecords.LOG, "log-1", log("log-1", 388, "restaurant"))

        syncOnce(b, server)
        syncOnce(a, server)
        syncOnce(b, server)

        assertEquals(true, a.record(SyncRecords.LOG, "log-1")?.deleted)
        assertEquals(true, b.record(SyncRecords.LOG, "log-1")?.deleted)
        assertEquals(b.snapshotJson(), a.snapshotJson())
        // The weights B added on the way are still there on both devices.
        assertTrue(a.snapshot()["weight:2026-12-28"]!!.contains("\"weightKg\":71.6"))
    }

    @Test
    fun `applying the same operations twice through the transport changes nothing`() {
        val server = InMemoryTransport()
        val a = SyncEngine.create("device-a")
        val firstOp = a.put(SyncRecords.LOG, "log-1", log("log-1", 310))
        val secondOp = a.put(SyncRecords.WEIGHT, "2026-12-29", JSONObject().put("date", "2026-12-29").put("weightKg", 71.4))

        val first = syncOnce(a, server)
        val second = syncOnce(a, server)

        assertEquals(2, first.pushed)
        assertEquals(0, second.pushed)
        assertEquals(0, second.applied)
        assertEquals(2, server.storedCount)

        // A server that saw the same push twice (a retry after a dropped response) keeps one copy.
        val retried = server.push("device-a", listOf(firstOp, secondOp))
        assertEquals(0, retried.acceptedOpIds.size)
        assertEquals(2, server.storedCount)

        // And a device that receives the same operations again does not change a record.
        val before = a.snapshotJson()
        assertEquals(0, a.receiveAll(listOf(firstOp, secondOp)))
        assertEquals(before, a.snapshotJson())
    }

    @Test
    fun `a device that has been offline catches up from its cursor`() {
        val server = InMemoryTransport()
        val a = SyncEngine.create("device-a")
        val b = SyncEngine.create("device-b")

        for (i in 1..20) a.put(SyncRecords.LOG, "log-$i", log("log-$i", 200 + i))
        val first = syncOnce(a, server)
        assertEquals(20, first.pushed)

        val caughtUp = syncOnce(b, server)
        assertEquals(20, caughtUp.pulled)
        assertEquals(20, caughtUp.applied)
        assertEquals(a.snapshotJson(), b.snapshotJson())
        assertEquals(20L, b.cursor)

        // Five more changes, then the same device syncs again: it pulls only the new ones.
        for (i in 21..25) a.put(SyncRecords.LOG, "log-$i", log("log-$i", 200 + i))
        syncOnce(a, server)
        val incremental = syncOnce(b, server)

        assertEquals(5, incremental.pulled)
        assertEquals(5, incremental.applied)
        assertEquals(25L, b.cursor)
        assertEquals(a.snapshotJson(), b.snapshotJson())
    }

    @Test
    fun `a fresh device with no data pulls everything and ends up identical`() {
        val server = InMemoryTransport()
        val a = SyncEngine.create("device-a")
        a.put(SyncRecords.LOG, "log-1", log("log-1", 310))
        a.put(SyncRecords.WEIGHT, "2026-12-29", JSONObject().put("date", "2026-12-29").put("weightKg", 71.4))
        a.put(SyncRecords.SETTINGS, SyncRecords.SINGLETON_KEY, JSONObject().put("themeMode", "dark"))
        a.delete(SyncRecords.LOG, "log-2")
        syncOnce(a, server)

        val fresh = SyncEngine.create("device-new")
        val result = syncOnce(fresh, server)

        assertEquals(4, result.applied)
        assertEquals(a.snapshotJson(), fresh.snapshotJson())
        assertEquals(a.tombstones(), fresh.tombstones())
        assertTrue(fresh.clock >= a.clock)
    }

    @Test
    fun `keeps the outbox and the cursor across a restart`() {
        val store = MemorySyncStore()
        val engine = restoreEngine(store, "device-a")
        engine.put(SyncRecords.LOG, "log-1", log("log-1", 310))
        engine.put(SyncRecords.LOG, "log-2", log("log-2", 156))
        store.save(engine.toJson())

        val restored = restoreEngine(store, "device-a")
        assertEquals(2, restored.pendingCount)
        assertEquals(engine.snapshotJson(), restored.snapshotJson())

        val server = InMemoryTransport()
        syncOnce(restored, server)
        store.save(restored.toJson())

        val afterRestart = restoreEngine(store, "device-a")
        assertEquals(0, afterRestart.pendingCount)
        assertEquals(2L, afterRestart.cursor)
        assertEquals(engine.snapshotJson(), afterRestart.snapshotJson())
    }

    @Test
    fun `refuses to load a store that belongs to another device`() {
        val store = MemorySyncStore()
        store.save(SyncEngine.create("device-a").toJson())
        val failure = assertThrows(IllegalArgumentException::class.java) {
            restoreEngine(store, "device-b")
        }
        assertNotNull(failure.message)
        assertTrue(failure.message!!.contains("belongs to device-a"))
    }
}
