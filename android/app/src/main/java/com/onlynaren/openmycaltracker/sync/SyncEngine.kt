package com.onlynaren.openmycaltracker.sync

import org.json.JSONObject

/**
 * A local-first merge engine: one device's records, its outbox of changes the server has not
 * accepted yet, and the cursor of what it has already pulled.
 *
 * This is the Kotlin twin of `src/sync/engine.ts`, and it implements the same rule:
 *
 *   a record's version is (clock, deviceId); the higher clock wins, and with equal clocks the
 *   lexicographically greater device id wins. That is a total order, so every device reaches the
 *   same state from the same operations whatever order they arrive in.
 *
 * It never touches the network or storage itself. `SyncTransport.kt` moves operations between
 * devices and `SyncStore.kt` writes the state down; both are interfaces so this class stays pure
 * and testable on a plain JVM.
 */
class SyncEngine private constructor(private val state: SyncState) {

    val deviceId: String get() = state.deviceId

    /** The highest Lamport clock this device has seen. */
    val clock: Long get() = state.clock

    /** The last server cursor this device has applied. */
    val cursor: Long get() = state.cursor

    /** Changes made on this device that the server has not accepted yet. */
    val pendingCount: Int get() = state.outbox.size

    fun pendingOps(): List<SyncOperation> = state.outbox.toList()

    fun record(kind: String, key: String): RecordState? = state.records[recordId(kind, key)]

    /** Every record the engine holds, tombstones included, in a stable order. */
    fun allRecords(): List<RecordState> = state.records.keys.sorted().mapNotNull { state.records[it] }

    /** The live records as `kind:key -> canonical record JSON`. Deleted records are left out. */
    fun snapshot(): Map<String, String> {
        val out = linkedMapOf<String, String>()
        for (id in state.records.keys.sorted()) {
            val record = state.records.getValue(id)
            if (!record.deleted) out[id] = record.valueJson ?: "null"
        }
        return out
    }

    /** `snapshot()` as stable JSON, for comparing two devices. */
    fun snapshotJson(): String {
        val sb = StringBuilder("{")
        var first = true
        for ((id, value) in snapshot()) {
            if (!first) sb.append(',')
            first = false
            sb.append(SyncJson.quote(id)).append(':').append(value)
        }
        return sb.append('}').toString()
    }

    /** Keys of every record that is currently deleted, sorted. */
    fun tombstones(): List<String> = state.records.keys.sorted().filter { state.records.getValue(it).deleted }

    /** Record one local change. It applies immediately and joins the outbox. */
    fun put(kind: String, key: String, value: Any?): SyncOperation =
        putJson(kind, key, SyncJson.canonical(value))

    /** Record one local change whose body is already canonical JSON. */
    fun putJson(kind: String, key: String, valueJson: String): SyncOperation {
        require(kind.isNotEmpty()) { "a put needs a record kind" }
        require(key.isNotEmpty()) { "a put needs a record key" }
        return applyLocal(kind, key, SyncOperation.TYPE_PUT, valueJson)
    }

    /** Record one local delete. The record leaves the snapshot but its tombstone stays. */
    fun delete(kind: String, key: String): SyncOperation =
        applyLocal(kind, key, SyncOperation.TYPE_DELETE, null)

    private fun applyLocal(kind: String, key: String, type: String, valueJson: String?): SyncOperation {
        val clock = state.clock + 1
        val seq = state.seq + 1
        val op = SyncOperation(
            opId = "${state.deviceId}:$seq",
            deviceId = state.deviceId,
            seq = seq,
            clock = clock,
            kind = kind,
            key = key,
            type = type,
            valueJson = valueJson,
            at = System.currentTimeMillis()
        )
        state.clock = clock
        state.seq = seq
        state.records[recordId(kind, key)] = RecordState(
            kind = kind,
            key = key,
            deleted = type == SyncOperation.TYPE_DELETE,
            valueJson = valueJson,
            clock = clock,
            deviceId = state.deviceId,
            opId = op.opId
        )
        state.outbox.add(op)
        remember(op.opId)
        return op
    }

    /**
     * Apply one operation from another device, or a replayed one. The clock moves past every
     * operation seen, even a stale one, so this device's next change is causally after it.
     */
    fun receive(op: SyncOperation): ReceiveOutcome {
        op.validate()
        if (op.clock > state.clock) state.clock = op.clock
        if (state.appliedOpIds.contains(op.opId)) return ReceiveOutcome.DUPLICATE

        val id = recordId(op.kind, op.key)
        val current = state.records[id]
        if (current != null &&
            compareVersions(op.clock, op.deviceId, current.clock, current.deviceId) <= 0
        ) {
            return ReceiveOutcome.STALE
        }

        state.records[id] = RecordState(
            kind = op.kind,
            key = op.key,
            deleted = op.isDelete,
            valueJson = op.valueJson,
            clock = op.clock,
            deviceId = op.deviceId,
            opId = op.opId
        )
        remember(op.opId)
        return ReceiveOutcome.APPLIED
    }

    /** Apply a page of operations, returning how many changed a record. */
    fun receiveAll(ops: List<SyncOperation>): Int {
        var applied = 0
        for (op in ops) {
            if (receive(op) == ReceiveOutcome.APPLIED) applied += 1
        }
        return applied
    }

    /** Drop operations the server accepted from the outbox. Returns how many left. */
    fun ack(opIds: Collection<String>): Int {
        val accepted = opIds.toSet()
        val before = state.outbox.size
        state.outbox.removeAll { accepted.contains(it.opId) }
        return before - state.outbox.size
    }

    /** Move the pull cursor forward. Never backwards: a server cannot unsend an operation. */
    fun advanceCursor(cursor: Long) {
        if (cursor > state.cursor) state.cursor = cursor
    }

    /** The whole state, as JSON, for `SyncStore` to write down. */
    fun toJson(): String {
        val sb = StringBuilder("{")
        sb.append("\"version\":1")
        sb.append(",\"deviceId\":").append(SyncJson.quote(state.deviceId))
        sb.append(",\"clock\":").append(state.clock)
        sb.append(",\"seq\":").append(state.seq)
        sb.append(",\"cursor\":").append(state.cursor)

        sb.append(",\"records\":{")
        var first = true
        for (id in state.records.keys.sorted()) {
            val record = state.records.getValue(id)
            if (!first) sb.append(',')
            first = false
            sb.append(SyncJson.quote(id)).append(":{")
            sb.append("\"kind\":").append(SyncJson.quote(record.kind))
            sb.append(",\"key\":").append(SyncJson.quote(record.key))
            sb.append(",\"deleted\":").append(if (record.deleted) "true" else "false")
            sb.append(",\"value\":").append(record.valueJson ?: "null")
            sb.append(",\"clock\":").append(record.clock)
            sb.append(",\"deviceId\":").append(SyncJson.quote(record.deviceId))
            sb.append(",\"opId\":").append(SyncJson.quote(record.opId))
            sb.append('}')
        }

        sb.append("},\"outbox\":[")
        state.outbox.forEachIndexed { index, op ->
            if (index > 0) sb.append(',')
            sb.append(op.toJsonString())
        }

        sb.append("],\"appliedOpIds\":[")
        state.appliedOpIds.forEachIndexed { index, id ->
            if (index > 0) sb.append(',')
            sb.append(SyncJson.quote(id))
        }

        return sb.append("]}").toString()
    }

    private fun remember(opId: String) {
        state.appliedOpIds.add(opId)
        val overflow = state.appliedOpIds.size - APPLIED_OP_MEMORY
        if (overflow > 0) repeat(overflow) { state.appliedOpIds.removeAt(0) }
    }

    companion object {
        /** How many applied operation ids the fast path remembers. */
        const val APPLIED_OP_MEMORY = 2048

        /** The map key for one record. Kinds never collide, so a weight and a day's meta can share a date. */
        fun recordId(kind: String, key: String): String = "$kind:$key"

        /** The merge rule in one function: positive when `a` is newer than `b`. */
        fun compareVersions(aClock: Long, aDeviceId: String, bClock: Long, bDeviceId: String): Int {
            if (aClock != bClock) return if (aClock > bClock) 1 else -1
            if (aDeviceId != bDeviceId) return if (aDeviceId > bDeviceId) 1 else -1
            return 0
        }

        fun create(deviceId: String): SyncEngine {
            require(deviceId.isNotEmpty()) { "a sync engine needs a device id" }
            return SyncEngine(SyncState(deviceId))
        }

        /** Restore from what [toJson] wrote. */
        fun fromJson(raw: String): SyncEngine {
            val json = JSONObject(raw)
            val deviceId = json.optString("deviceId", "")
            require(deviceId.isNotEmpty()) { "sync state is missing its device id" }
            val state = SyncState(
                deviceId = deviceId,
                clock = json.optLong("clock", 0L),
                seq = json.optInt("seq", 0),
                cursor = json.optLong("cursor", 0L)
            )

            val records = json.optJSONObject("records")
            if (records != null) {
                for (id in records.keys().asSequence()) {
                    val o = records.getJSONObject(id)
                    val deleted = o.optBoolean("deleted", false)
                    state.records[id] = RecordState(
                        kind = o.getString("kind"),
                        key = o.getString("key"),
                        deleted = deleted,
                        valueJson = if (deleted) null else SyncJson.canonical(o.opt("value")),
                        clock = o.getLong("clock"),
                        deviceId = o.getString("deviceId"),
                        opId = o.getString("opId")
                    )
                }
            }

            val outbox = json.optJSONArray("outbox")
            if (outbox != null) {
                for (i in 0 until outbox.length()) {
                    state.outbox.add(SyncOperation.fromJson(outbox.getJSONObject(i)))
                }
            }

            val applied = json.optJSONArray("appliedOpIds")
            if (applied != null) {
                for (i in 0 until applied.length()) state.appliedOpIds.add(applied.getString(i))
            }

            return SyncEngine(state)
        }
    }
}
