package com.onlynaren.openmycaltracker.sync

import android.content.Context

/**
 * Where the engine's state lives between launches: records, the outbox of unpushed changes, and
 * the pull cursor. A device with sync switched off never creates one of these.
 *
 * The state is kept as the JSON [SyncEngine.toJson] writes, so a store is only responsible for
 * keeping one string safe.
 */
interface SyncStore {
    fun load(): String?
    fun save(stateJson: String)
    fun clear()
}

/** For tests, and for a device that has sync configured but no storage to write to yet. */
class MemorySyncStore : SyncStore {
    private var stateJson: String? = null

    override fun load(): String? = stateJson

    override fun save(stateJson: String) {
        this.stateJson = stateJson
    }

    override fun clear() {
        stateJson = null
    }
}

/**
 * The durable store the Android app would use. It writes to its own preferences file, so the
 * existing `openmycaltracker_store` (logs, weights, settings) is untouched.
 */
class PrefsSyncStore(context: Context) : SyncStore {
    private val prefs = context.getSharedPreferences("openmycaltracker_sync", Context.MODE_PRIVATE)

    override fun load(): String? = prefs.getString(KEY, null)

    override fun save(stateJson: String) {
        prefs.edit().putString(KEY, stateJson).apply()
    }

    override fun clear() {
        prefs.edit().remove(KEY).apply()
    }

    private companion object {
        const val KEY = "state"
    }
}

/** Load a device's engine from its store, or start a fresh one and save it. */
fun restoreEngine(store: SyncStore, deviceId: String): SyncEngine {
    val saved = store.load()
    if (saved != null) {
        val engine = SyncEngine.fromJson(saved)
        require(engine.deviceId == deviceId) {
            "sync store belongs to ${engine.deviceId}, not $deviceId"
        }
        return engine
    }
    val engine = SyncEngine.create(deviceId)
    store.save(engine.toJson())
    return engine
}
