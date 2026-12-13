package app.daybook.server

import app.daybook.sync.KeySeparator
import app.daybook.sync.Mutation
import app.daybook.sync.MutationResult
import app.daybook.sync.MutationStatus
import app.daybook.sync.PullResponse
import app.daybook.sync.RemoteRecord
import app.daybook.sync.SyncCatalog
import app.daybook.sync.SyncJson
import app.daybook.sync.SyncLimits
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.sql.Connection
import java.util.UUID
import javax.sql.DataSource

/**
 * The server's half of sync: compare-and-set writes, history by sequence number, and
 * exactly-once application of each mutation id.
 *
 * Concurrency: a push locks the account's row (SELECT ... FOR UPDATE) for its whole
 * transaction, so pushes for one account apply one after another, sequence numbers
 * commit in order, and a pull never skips a change that commits later with a lower
 * number. Different accounts never wait for each other.
 */
class SyncStore(private val db: DataSource, private val maxRecordBytes: Int = SyncLimits.MaxRecordBytes) {

    fun push(userId: UUID, deviceId: String, mutations: List<Mutation>): List<MutationResult> {
        if (mutations.size > SyncLimits.MaxMutationsPerPush) throw ApiException(413, "At most ${SyncLimits.MaxMutationsPerPush} changes per request.")
        return db.transaction { c ->
            var seq = c.queryOne("SELECT last_seq FROM users WHERE id = ? FOR UPDATE", userId) { it.getLong(1) }
                ?: throw ApiException(401, "Unknown account.")
            val results = mutations.map { m ->
                val problem = validate(m)
                if (problem != null) return@map MutationResult(m.mutationId, MutationStatus.Rejected, message = problem)

                // Seen before: report the original outcome, change nothing.
                c.queryOne("SELECT version FROM mutations WHERE user_id = ? AND mutation_id = ?", userId, m.mutationId) { it.getLong(1) }
                    ?.let { return@map MutationResult(m.mutationId, MutationStatus.Duplicate, version = it) }

                val current = c.queryOne(
                    "SELECT version, seq, deleted, data::text FROM records WHERE user_id = ? AND entity = ? AND id = ?",
                    userId, m.entity, m.id,
                ) { RemoteRecord(m.entity, m.id, it.getLong(1), it.getLong(2), it.getBoolean(3), it.getString(4)?.let(::parseObject)) }

                when {
                    // Already exactly this: nothing to write, and no reason to call it a conflict.
                    current != null && current.deleted == m.deleted && (m.deleted || current.data == m.data) -> {
                        remember(c, userId, m, current.version)
                        MutationResult(m.mutationId, MutationStatus.Applied, version = current.version)
                    }
                    current == null || current.version == m.baseVersion -> {
                        val version = (current?.version ?: 0) + 1
                        seq += 1
                        c.update(
                            """
                            INSERT INTO records(user_id, entity, id, version, seq, deleted, data, updated_by_device, updated_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?::jsonb, ?, now())
                            ON CONFLICT (user_id, entity, id) DO UPDATE SET
                                version = excluded.version, seq = excluded.seq, deleted = excluded.deleted,
                                data = excluded.data, updated_by_device = excluded.updated_by_device, updated_at = now()
                            """.trimIndent(),
                            userId, m.entity, m.id, version, seq, m.deleted,
                            if (m.deleted) null else SyncJson.encodeToString(JsonObject.serializer(), m.data!!),
                            deviceId.take(100),
                        )
                        remember(c, userId, m, version)
                        MutationResult(m.mutationId, MutationStatus.Applied, version = version)
                    }
                    // Not remembered: a retry re-evaluates against whatever is current then.
                    else -> MutationResult(m.mutationId, MutationStatus.Conflict, current = current)
                }
            }
            c.update("UPDATE users SET last_seq = ? WHERE id = ?", seq, userId)
            results
        }
    }

    /**
     * Changes after [since], oldest first. A cursor beyond anything this account has
     * (a server restored from an older backup) can't be served: the client must resync.
     */
    fun pull(userId: UUID, since: Long, limit: Int): PullResponse = db.transaction { c ->
        val page = limit.coerceIn(1, SyncLimits.MaxPullPage)
        val last = c.queryOne("SELECT last_seq FROM users WHERE id = ?", userId) { it.getLong(1) } ?: throw ApiException(401, "Unknown account.")
        if (since > last) throw ApiException(409, ResyncRequired)
        val rows = c.query(
            "SELECT entity, id, version, seq, deleted, data::text FROM records WHERE user_id = ? AND seq > ? ORDER BY seq LIMIT ?",
            userId, since.coerceAtLeast(0), page + 1,
        ) { RemoteRecord(it.getString(1), it.getString(2), it.getLong(3), it.getLong(4), it.getBoolean(5), it.getString(6)?.let(::parseObject)) }
        val changes = rows.take(page)
        PullResponse(changes, changes.lastOrNull()?.seq ?: since.coerceAtLeast(0), hasMore = rows.size > page)
    }

    private fun remember(c: Connection, userId: UUID, m: Mutation, version: Long) {
        c.update("INSERT INTO mutations(user_id, mutation_id, entity, id, version) VALUES (?, ?, ?, ?, ?)", userId, m.mutationId, m.entity, m.id, version)
    }

    private fun validate(m: Mutation): String? {
        val spec = SyncCatalog[m.entity] ?: return "Unknown entity “${m.entity}”."
        if (m.mutationId.isBlank() || m.mutationId.length > 100) return "Bad mutation id."
        if (m.id.isBlank() || m.id.length > 300) return "Bad record id."
        if (m.deleted == (m.data != null)) return "A change is either a deletion or a record, not both."
        val data = m.data
        if (data != null) {
            val key = spec.keyColumns.joinToString(KeySeparator) { (data[it] as? JsonPrimitive)?.content.orEmpty() }
            if (key != m.id) return "The record's key columns don't match its id."
            if (data.toString().encodeToByteArray().size > maxRecordBytes) return "Record too large."
        }
        val keys = spec.syncedKeys
        if (keys != null && m.id !in keys) return "“${m.id}” isn't synced."
        return null
    }

    private fun parseObject(text: String): JsonObject = SyncJson.parseToJsonElement(text) as JsonObject

    companion object {
        const val ResyncRequired = "resync_required"
    }
}
