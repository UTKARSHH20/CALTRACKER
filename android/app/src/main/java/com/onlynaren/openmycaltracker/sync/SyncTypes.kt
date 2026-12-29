package com.onlynaren.openmycaltracker.sync

import org.json.JSONObject

/**
 * One change to one record, as it travels between devices.
 *
 * Field for field the same as `SyncOperation` in `src/sync/types.ts`. The record's body is kept as
 * canonical JSON text so it round-trips through `SharedPreferences` and the wire without the
 * engine having to understand the record's own fields. `docs/sync-engine.md` describes the rule.
 */
data class SyncOperation(
    /** Unique across every device: `deviceId:seq`. Replaying an opId is a no-op. */
    val opId: String,
    val deviceId: String,
    /** This device's operation counter, starting at 1. */
    val seq: Int,
    /** Lamport clock when the change was made. Decides the winner. */
    val clock: Long,
    /** Record kind: `log`, `dayMeta`, `weight`, `customFood`, `recipe`, `plan`, `settings`. */
    val kind: String,
    /** Record key inside its kind: a log id, a date, or `singleton`. */
    val key: String,
    /** `put` or `delete`. */
    val type: String,
    /** Canonical JSON of the record, for a put. Null on a delete. */
    val valueJson: String? = null,
    /** Wall-clock milliseconds, for display only. Never used to order operations. */
    val at: Long = 0L
) {
    val isDelete: Boolean get() = type == TYPE_DELETE

    fun toJsonString(): String {
        val sb = StringBuilder("{")
        sb.append("\"opId\":").append(SyncJson.quote(opId))
        sb.append(",\"deviceId\":").append(SyncJson.quote(deviceId))
        sb.append(",\"seq\":").append(seq)
        sb.append(",\"clock\":").append(clock)
        sb.append(",\"kind\":").append(SyncJson.quote(kind))
        sb.append(",\"key\":").append(SyncJson.quote(key))
        sb.append(",\"type\":").append(SyncJson.quote(type))
        if (!isDelete && valueJson != null) sb.append(",\"value\":").append(valueJson)
        if (at > 0) sb.append(",\"at\":").append(at)
        return sb.append('}').toString()
    }

    companion object {
        const val TYPE_PUT = "put"
        const val TYPE_DELETE = "delete"

        fun fromJson(json: JSONObject): SyncOperation {
            val type = json.getString("type")
            val op = SyncOperation(
                opId = json.getString("opId"),
                deviceId = json.getString("deviceId"),
                seq = json.getInt("seq"),
                clock = json.getLong("clock"),
                kind = json.getString("kind"),
                key = json.getString("key"),
                type = type,
                valueJson = if (type == TYPE_PUT && json.has("value")) SyncJson.canonical(json.opt("value")) else null,
                at = json.optLong("at", 0L)
            )
            op.validate()
            return op
        }
    }

    /** Throws when the operation cannot be applied safely. */
    fun validate() {
        require(opId.isNotEmpty()) { "sync operation is missing opId" }
        require(deviceId.isNotEmpty()) { "sync operation is missing deviceId" }
        require(kind.isNotEmpty()) { "sync operation is missing kind" }
        require(key.isNotEmpty()) { "sync operation is missing key" }
        require(type == TYPE_PUT || type == TYPE_DELETE) { "unknown sync operation type $type" }
        require(seq >= 1) { "sync operation seq must be a positive integer" }
        require(clock >= 0) { "sync operation clock must be a non-negative integer" }
        require(type != TYPE_PUT || valueJson != null) { "a put operation needs a value" }
    }
}

/** What the engine keeps for one record, including the version that last touched it. */
data class RecordState(
    val kind: String,
    val key: String,
    val deleted: Boolean,
    /** Canonical JSON of the record, or null when deleted. */
    val valueJson: String?,
    val clock: Long,
    val deviceId: String,
    val opId: String
)

/** What happened when an operation arrived. */
enum class ReceiveOutcome {
    /** The record changed. */
    APPLIED,

    /** The operation is older than the record's current version and was ignored. */
    STALE,

    /** The same operation was already applied. */
    DUPLICATE
}

/**
 * Everything the engine has to keep on disk to survive a restart: the records (tombstones
 * included), the outbox of unpushed operations, and the pull cursor.
 */
class SyncState(
    val deviceId: String,
    var clock: Long = 0L,
    var seq: Int = 0,
    var cursor: Long = 0L,
    val records: MutableMap<String, RecordState> = linkedMapOf(),
    val outbox: MutableList<SyncOperation> = mutableListOf(),
    val appliedOpIds: MutableList<String> = mutableListOf()
)
