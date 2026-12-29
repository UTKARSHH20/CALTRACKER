package com.onlynaren.openmycaltracker.sync

/**
 * The two calls a real backend has to serve. Nothing else in the sync layer talks to the network.
 *
 *  - [push] sends the operations this device made since the last successful push. The server
 *    assigns each new operation a strictly increasing server sequence number, ignores an
 *    operation id it has already accepted, and returns the ids it accepted plus the cursor it is
 *    now at.
 *  - [pull] returns every accepted operation whose server sequence number is greater than the
 *    cursor the device sends, in server order, plus the new cursor.
 *
 * `docs/sync-engine.md` lists what the server has to guarantee for the merge to stay
 * deterministic.
 */
interface SyncTransport {
    fun push(deviceId: String, ops: List<SyncOperation>): PushResult
    fun pull(cursor: Long, limit: Int = 500): PullResult
}

data class PushResult(
    /** Operation ids the server stored. A retry of an already-stored id is not repeated here. */
    val acceptedOpIds: List<String>,
    /** The server cursor after this push. */
    val cursor: Long
)

data class PullResult(
    /** Accepted operations with a server sequence number greater than the requested cursor. */
    val ops: List<SyncOperation>,
    /** Cursor to send next time. Equals the requested cursor when nothing came back. */
    val cursor: Long,
    /** True when the server has more operations waiting past this page. */
    val hasMore: Boolean
)

data class SyncSummary(val pushed: Int, val pulled: Int, val applied: Int, val cursor: Long)

/**
 * The one transport implementation in this change: an in-memory stand-in for the server, used by
 * the tests. It behaves the way the real thing must: it dedupes by opId, hands out a monotonic
 * server sequence number, and pages pulls from a cursor.
 */
class InMemoryTransport : SyncTransport {

    private class StoredOp(val serverSeq: Long, val op: SyncOperation)

    private val log = mutableListOf<StoredOp>()
    private val accepted = mutableSetOf<String>()
    private var serverSeq = 0L

    val storedCount: Int get() = log.size

    override fun push(deviceId: String, ops: List<SyncOperation>): PushResult {
        val acceptedOpIds = mutableListOf<String>()
        for (op in ops) {
            if (accepted.contains(op.opId)) continue
            accepted.add(op.opId)
            serverSeq += 1
            log.add(StoredOp(serverSeq, op))
            acceptedOpIds.add(op.opId)
        }
        return PushResult(acceptedOpIds, serverSeq)
    }

    override fun pull(cursor: Long, limit: Int): PullResult {
        val waiting = log.filter { it.serverSeq > cursor }
        val page = waiting.take(limit)
        return PullResult(
            ops = page.map { it.op },
            cursor = if (page.isEmpty()) cursor else page[page.size - 1].serverSeq,
            hasMore = waiting.size > page.size
        )
    }
}

/**
 * One round of sync: push what is pending, then pull everything past the cursor. Safe to run
 * repeatedly: the engine ignores anything it has already applied.
 */
fun syncOnce(engine: SyncEngine, transport: SyncTransport): SyncSummary {
    var pushed = 0
    val pending = engine.pendingOps()
    if (pending.isNotEmpty()) {
        val result = transport.push(engine.deviceId, pending)
        pushed = engine.ack(result.acceptedOpIds)
    }

    var pulled = 0
    var applied = 0
    while (true) {
        val page = transport.pull(engine.cursor)
        pulled += page.ops.size
        applied += engine.receiveAll(page.ops)
        engine.advanceCursor(page.cursor)
        if (!page.hasMore || page.ops.isEmpty()) break
    }

    return SyncSummary(pushed, pulled, applied, engine.cursor)
}
