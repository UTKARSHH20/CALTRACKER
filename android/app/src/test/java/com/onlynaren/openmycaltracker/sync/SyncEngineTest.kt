package com.onlynaren.openmycaltracker.sync

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The merge rules, pinned by `shared/sync-merge-cases.json`, which the web test
 * (`src/sync/__tests__/syncMerge.test.ts`) reads too. The point is not that this engine agrees
 * with itself: it is that the same operations reach the same records on both platforms, in any
 * arrival order.
 *
 * The file reaches this test through the `test` source set's `shared` resources directory in
 * `app/build.gradle.kts`, as `/sync-merge-cases.json`.
 */
class SyncEngineTest {

    private val fixture: JSONObject by lazy {
        val stream = javaClass.getResourceAsStream("/sync-merge-cases.json")
            ?: error(
                "shared/sync-merge-cases.json is not on the test classpath. Check the `shared` " +
                    "resources directory in app/build.gradle.kts."
            )
        JSONObject(stream.bufferedReader().use { it.readText() })
    }

    private fun recordJson(name: String): String =
        SyncJson.canonical(fixture.getJSONObject("records").getJSONObject(name))

    private fun cases(): List<JSONObject> {
        val array = fixture.getJSONArray("cases")
        return List(array.length()) { i -> array.getJSONObject(i) }
    }

    private fun ops(case: JSONObject): List<SyncOperation> {
        val array = case.getJSONArray("ops")
        return List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val type = o.getString("type")
            SyncOperation(
                opId = o.getString("opId"),
                deviceId = o.getString("deviceId"),
                seq = o.getInt("seq"),
                clock = o.getLong("clock"),
                kind = o.getString("kind"),
                key = o.getString("key"),
                type = type,
                valueJson = if (type == SyncOperation.TYPE_PUT) recordJson(o.getString("value")) else null
            )
        }
    }

    private fun expectedSnapshotJson(case: JSONObject): String {
        val live = case.getJSONObject("expected").getJSONObject("live")
        val keys = live.keys().asSequence().toList().sorted()
        val sb = StringBuilder("{")
        var first = true
        for (id in keys) {
            if (!first) sb.append(',')
            first = false
            sb.append(SyncJson.quote(id)).append(':').append(recordJson(live.getString(id)))
        }
        return sb.append('}').toString()
    }

    private fun expectedTombstones(case: JSONObject): List<String> {
        val array = case.getJSONObject("expected").getJSONArray("tombstones")
        return List(array.length()) { i -> array.getString(i) }
    }

    /** Every arrival order the same operations are replayed in. */
    private fun orders(list: List<SyncOperation>): List<Pair<String, List<SyncOperation>>> = listOf(
        "as listed" to list,
        "reversed" to list.reversed(),
        "by op id" to list.sortedBy { it.opId },
        "by clock then device" to list.sortedWith(compareBy<SyncOperation>({ it.clock }, { it.deviceId })),
        "rotated" to if (list.size > 1) list.drop(1) + list.first() else list
    )

    @Test
    fun `the fixture documents the rule the engine implements`() {
        val rule = fixture.getJSONObject("rule")
        assertTrue(rule.getString("winner").contains("highest Lamport clock"))
        assertTrue(rule.getString("tieBreak").contains("deviceId"))
        assertTrue(cases().size >= 8)
    }

    @Test
    fun `every shared case reaches the expected records in any arrival order`() {
        for (case in cases()) {
            val name = case.getString("name")
            val expectedSnapshot = expectedSnapshotJson(case)
            val expectedTombs = expectedTombstones(case)
            for ((label, ordered) in orders(ops(case))) {
                val engine = SyncEngine.create("observer")
                engine.receiveAll(ordered)
                assertEquals("$name ($label): records", expectedSnapshot, engine.snapshotJson())
                assertEquals("$name ($label): tombstones", expectedTombs, engine.tombstones())
            }
        }
    }

    @Test
    fun `every shared case is a no-op the second time the same operations arrive`() {
        for (case in cases()) {
            val name = case.getString("name")
            val list = ops(case)
            val engine = SyncEngine.create("observer")
            engine.receiveAll(list)
            val before = engine.snapshotJson()
            val beforeTombstones = engine.tombstones()

            val appliedAgain = engine.receiveAll(list)

            assertEquals("$name: applied again", 0, appliedAgain)
            assertEquals("$name: snapshot", before, engine.snapshotJson())
            assertEquals("$name: tombstones", beforeTombstones, engine.tombstones())
        }
    }

    @Test
    fun `compares versions by clock first then device id`() {
        assertEquals(1, SyncEngine.compareVersions(2, "device-a", 1, "device-z"))
        assertEquals(-1, SyncEngine.compareVersions(2, "device-a", 2, "device-b"))
        assertEquals(1, SyncEngine.compareVersions(2, "device-b", 2, "device-a"))
        assertEquals(0, SyncEngine.compareVersions(2, "device-b", 2, "device-b"))
    }

    @Test
    fun `keeps a tombstone instead of dropping the record outright`() {
        val engine = SyncEngine.create("device-a")
        engine.put(SyncRecords.LOG, "log-1", JSONObject().put("id", "log-1").put("kcal", 310))
        engine.delete(SyncRecords.LOG, "log-1")

        assertEquals(0, engine.snapshot().size)
        assertEquals(listOf("log:log-1"), engine.tombstones())
        val record = engine.record(SyncRecords.LOG, "log-1")
        assertTrue(record != null && record.deleted)
        assertNull(record?.valueJson)
    }

    @Test
    fun `lets a delete beat an edit the other device made earlier even if that edit arrives later`() {
        val engine = SyncEngine.create("device-c")
        engine.receive(
            SyncOperation(
                opId = "device-a:1",
                deviceId = "device-a",
                seq = 1,
                clock = 4,
                kind = SyncRecords.LOG,
                key = "log-1",
                type = SyncOperation.TYPE_DELETE
            )
        )
        val outcome = engine.receive(
            SyncOperation(
                opId = "device-b:1",
                deviceId = "device-b",
                seq = 1,
                clock = 3,
                kind = SyncRecords.LOG,
                key = "log-1",
                type = SyncOperation.TYPE_PUT,
                valueJson = "{\"id\":\"log-1\",\"kcal\":264}"
            )
        )

        assertEquals(ReceiveOutcome.STALE, outcome)
        assertEquals(0, engine.snapshot().size)
    }

    @Test
    fun `moves its clock past every operation it receives so the next local change wins`() {
        val engine = SyncEngine.create("device-a")
        engine.receive(
            SyncOperation(
                opId = "device-b:9",
                deviceId = "device-b",
                seq = 9,
                clock = 41,
                kind = SyncRecords.LOG,
                key = "log-1",
                type = SyncOperation.TYPE_PUT,
                valueJson = "{\"id\":\"log-1\",\"kcal\":310}"
            )
        )

        assertEquals(41L, engine.clock)
        val local = engine.put(SyncRecords.LOG, "log-2", JSONObject().put("id", "log-2").put("kcal", 156))
        assertEquals(42L, local.clock)
        assertEquals("device-a", engine.record(SyncRecords.LOG, "log-2")?.deviceId)
    }

    @Test
    fun `survives being written out and read back`() {
        val engine = SyncEngine.create("device-a")
        engine.put(SyncRecords.LOG, "log-1", JSONObject().put("id", "log-1").put("kcal", 310))
        engine.put(SyncRecords.WEIGHT, "2026-12-29", JSONObject().put("date", "2026-12-29").put("weightKg", 71.4))
        engine.delete(SyncRecords.LOG, "log-2")
        engine.advanceCursor(7L)

        val restored = SyncEngine.fromJson(engine.toJson())

        assertEquals("device-a", restored.deviceId)
        assertEquals(engine.snapshotJson(), restored.snapshotJson())
        assertEquals(engine.tombstones(), restored.tombstones())
        assertEquals(engine.pendingCount, restored.pendingCount)
        assertEquals(engine.pendingOps().map { it.opId }, restored.pendingOps().map { it.opId })
        assertEquals(7L, restored.cursor)
        assertEquals(engine.clock, restored.clock)
    }

    @Test
    fun `rejects a malformed operation instead of writing half a record`() {
        val engine = SyncEngine.create("device-a")

        assertThrows(IllegalArgumentException::class.java) {
            engine.receive(
                SyncOperation(
                    opId = "x:1",
                    deviceId = "x",
                    seq = 1,
                    clock = 1,
                    kind = SyncRecords.LOG,
                    key = "k",
                    type = SyncOperation.TYPE_PUT,
                    valueJson = null
                )
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            engine.receive(
                SyncOperation(
                    opId = "x:1",
                    deviceId = "x",
                    seq = 0,
                    clock = 1,
                    kind = SyncRecords.LOG,
                    key = "k",
                    type = SyncOperation.TYPE_DELETE
                )
            )
        }
        assertEquals(0, engine.snapshot().size)
    }
}
