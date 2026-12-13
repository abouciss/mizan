package app.daybook.data.sync

import app.cash.sqldelight.db.SqlDriver
import app.daybook.data.AppDispatchers
import app.daybook.data.db.DaybookDatabase
import app.daybook.data.db.Sync_outbox
import app.daybook.sync.Conflict
import app.daybook.sync.Credentials
import app.daybook.sync.EntitySpec
import app.daybook.sync.Mutation
import app.daybook.sync.MutationResult
import app.daybook.sync.MutationStatus
import app.daybook.sync.PushRequest
import app.daybook.sync.RemoteRecord
import app.daybook.sync.Session
import app.daybook.sync.SyncCatalog
import app.daybook.sync.SyncJson
import app.daybook.sync.SyncLimits
import app.daybook.sync.mergeRecords
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Clock
import kotlin.uuid.Uuid

/** The account this device syncs with. A null token means signed out (or the session ended). */
data class SyncAccountState(val server: String, val email: String, val userId: String, val token: String?)

/** What the background scheduler needs from the engine; a seam for testing the scheduler. */
interface SyncRunner {
    suspend fun isSignedIn(): Boolean
    /** Signed out by the server (expired or revoked), as opposed to by the person. */
    suspend fun sessionExpired(): Boolean
    suspend fun pendingCount(): Int
    suspend fun sync()
    /** The server refused the session: forget the token, remember why. */
    suspend fun endSession()
}

/**
 * The sync client. One run: pull what changed on the server, push what changed here,
 * pull again. Runs one at a time.
 *
 * Local-first: the app never waits for this. Writes land in SQLite with their outbox
 * entry (see [installSyncTriggers]); this only moves them when it can.
 *
 * Exactly-once: an outgoing change gets a mutation id when first sent, and the identical
 * mutation is re-sent until the server answers. A response lost on the way back makes
 * the retry a duplicate, which the server recognises.
 *
 * Interruptions: every step commits locally only after the server has answered, and the
 * pull cursor moves in the same transaction as the changes it covers, so stopping at any
 * point (crash, lost connection, app closed) leaves a state the next run continues from.
 */
class SyncEngine(
    private val database: DaybookDatabase,
    private val driver: SqlDriver,
    private val api: SyncApi,
    private val clock: Clock,
    private val dispatchers: AppDispatchers,
    private val deviceName: String = "Daybook",
    private val newMutationId: () -> String = { Uuid.random().toString() },
) : SyncRunner {
    private val q = database.syncQueries
    private val codec = RowCodec(driver)
    private val mutex = Mutex()
    private val tables = SyncCatalog.entities.map { it.name }.toTypedArray()

    // region Account

    suspend fun account(): SyncAccountState? = io {
        val server = state(Server) ?: return@io null
        val email = state(Email) ?: return@io null
        SyncAccountState(server, email, state(UserId).orEmpty(), state(Token))
    }

    override suspend fun isSignedIn(): Boolean = account()?.token != null

    override suspend fun sessionExpired(): Boolean = io { state(Expired) != null }

    override suspend fun pendingCount(): Int = io { q.pendingCount().executeAsOne().toInt() }

    /**
     * Signs in or registers. Switching to a different account than this device synced
     * with before starts over: everything here is queued for upload to the new account.
     */
    suspend fun signIn(server: String, email: String, password: String, createAccount: Boolean): Session {
        val url = server.trim().trimEnd('/')
        val credentials = Credentials(email.trim(), password, deviceName)
        val session = if (createAccount) api.register(url, credentials) else api.login(url, credentials)
        mutex.withLock {
            io {
                database.transaction {
                    val previous = state(UserId)
                    put(Server, url)
                    put(Email, session.email)
                    put(UserId, session.userId)
                    put(Token, session.token)
                    q.removeState(Expired)
                    if (previous != session.userId) startOver()
                }
            }
        }
        return session
    }

    /** Ends the session here and, if reachable, on the server. Local data and queued changes stay. */
    suspend fun signOut() {
        val account = account() ?: return
        account.token?.let { token -> runCatching { api.logout(account.server, token) } }
        io { q.removeState(Token) }
    }

    override suspend fun endSession() {
        io {
            database.transaction {
                q.removeState(Token)
                put(Expired, "1")
            }
        }
    }

    /** Forget what was synced and queue everything again. Same account: merges cleanly; new account: uploads all. */
    private fun startOver() {
        q.clearRecords()
        put(Cursor, "0")
        q.clearAllSent()
        codec.enqueueAll()
    }

    // endregion

    override suspend fun sync(): Unit = mutex.withLock {
        val account = account()?.takeIf { it.token != null } ?: throw SyncException.Unauthorized("Not signed in.")
        val token = account.token!!
        // First settle sends whose answer was lost: until the server says whether it
        // applied them, local changes can't be told apart from remote ones.
        pushAll(account.server, token, unansweredOnly = true)
        pullAll(account.server, token)
        pushAll(account.server, token)
        pullAll(account.server, token)
    }

    // region Pull

    private suspend fun pullAll(server: String, token: String) {
        var resynced = false
        while (true) {
            val since = io { state(Cursor)?.toLongOrNull() ?: 0 }
            val page = try {
                api.pull(server, token, since, SyncLimits.DefaultPullPage)
            } catch (e: SyncException.ResyncRequired) {
                if (resynced) throw SyncException.Transient("The server keeps asking for a resync.")
                resynced = true
                io { database.transaction { startOver() } }
                continue
            }
            io { applyRemote(page.changes, page.cursor) }
            notifyChanged()
            if (!page.hasMore) return
        }
    }

    /** Applies one page of server changes and advances the cursor, all or nothing. */
    private fun applyRemote(changes: List<RemoteRecord>, cursor: Long) = database.transaction {
        driver.execute(null, "PRAGMA defer_foreign_keys = ON", 0)
        q.beginApplying()
        for (change in changes) {
            val spec = SyncCatalog[change.entity] ?: continue // from a newer app version: not ours to apply
            val known = q.record(change.entity, change.id).executeAsOneOrNull()
            if (known != null && known.version >= change.version) continue // our own write coming back, or already seen
            val pending = q.outboxEntry(change.entity, change.id).executeAsOneOrNull()
            if (pending == null) {
                writeLocal(spec, change.id, if (change.deleted) null else change.data)
            } else {
                resolve(spec, change, known?.base, pending)
            }
            q.putRecord(change.entity, change.id, change.version, if (change.deleted) null else change.data?.toString())
        }
        q.endApplying()
        codec.repairOrphans()
        put(Cursor, cursor.toString())
    }

    // endregion

    // region Push

    private suspend fun pushAll(server: String, token: String, unansweredOnly: Boolean = false) {
        val device = io { deviceId() }
        repeat(MaxPushRounds) {
            val batch = io { database.transactionWithResult { prepareBatch(unansweredOnly) } }
            if (batch.isEmpty()) return
            val response = api.push(server, token, PushRequest(device, batch.map { it.second }))
            io { applyResults(batch, response.results.associateBy { it.mutationId }) }
            notifyChanged()
        }
    }

    /** The next changes to send. An unanswered mutation is re-sent exactly as before. */
    private fun prepareBatch(unansweredOnly: Boolean): List<Pair<Sync_outbox, Mutation>> =
        q.outbox(if (unansweredOnly) 1L else 0L, PushBatch.toLong()).executeAsList().mapNotNull { row ->
            val spec = SyncCatalog[row.entity] ?: run { q.removeOutbox(row.entity, row.entity_id); return@mapNotNull null }
            q.countAttempt(row.entity, row.entity_id)
            if (row.mutation_id != null) {
                row to Mutation(row.mutation_id, row.entity, row.entity_id, row.sent_base_version ?: 0, row.sent_deleted ?: false, row.sent_data?.let(::parse))
            } else {
                val data = codec.read(spec, row.entity_id)
                val base = q.record(row.entity, row.entity_id).executeAsOneOrNull()?.version ?: 0
                val mutation = Mutation(newMutationId(), row.entity, row.entity_id, base, data == null, data)
                q.markSent(mutation.mutationId, base, data == null, data?.toString(), row.entity, row.entity_id)
                row to mutation
            }
        }

    private fun applyResults(batch: List<Pair<Sync_outbox, Mutation>>, results: Map<String, MutationResult>) =
        database.transaction {
            driver.execute(null, "PRAGMA defer_foreign_keys = ON", 0)
            q.beginApplying()
            for ((row, mutation) in batch) {
                val result = results[mutation.mutationId] ?: continue // unanswered: re-sent next time
                when (result.status) {
                    MutationStatus.Applied, MutationStatus.Duplicate -> {
                        val version = result.version ?: continue
                        val known = q.record(row.entity, row.entity_id).executeAsOneOrNull()
                        // A pull may already have brought something newer; never step back.
                        if (known == null || version > known.version) {
                            q.putRecord(row.entity, row.entity_id, version, if (mutation.deleted) null else mutation.data?.toString())
                        }
                        q.removeOutboxIfUnchanged(row.entity, row.entity_id)
                        q.clearSent(row.entity, row.entity_id) // if changed since: send the newer state next
                    }
                    MutationStatus.Conflict -> {
                        val current = result.current ?: continue
                        val spec = SyncCatalog[row.entity] ?: continue
                        q.clearSent(row.entity, row.entity_id)
                        val known = q.record(row.entity, row.entity_id).executeAsOneOrNull()
                        val pending = q.outboxEntry(row.entity, row.entity_id).executeAsOne()
                        resolve(spec, current, known?.base, pending)
                        q.putRecord(row.entity, row.entity_id, current.version, if (current.deleted) null else current.data?.toString())
                    }
                    MutationStatus.Rejected -> {
                        q.removeOutbox(row.entity, row.entity_id)
                        q.addConflict(
                            row.entity, row.entity_id, mutation.data?.let(::labelOf), "record", null, null,
                            "The server refused this change (${result.message}); it stays on this device only.",
                            clock.now().toEpochMilliseconds(),
                        )
                    }
                }
            }
            q.endApplying()
            codec.repairOrphans()
        }

    // endregion

    // region Resolution

    /**
     * A record changed both here (it is in the outbox) and on the server: merge, keep the
     * result locally, and leave the outbox entry only if the result still differs from the
     * server's. What the merge overruled goes to the conflict log.
     */
    private fun resolve(spec: EntitySpec, remote: RemoteRecord, baseText: String?, pending: Sync_outbox) {
        val local = codec.read(spec, remote.id)
        val remoteData = if (remote.deleted) null else remote.data
        val result = mergeRecords(spec, baseText?.let(::parse), local, remoteData)
        if (result.merged != local) writeLocal(spec, remote.id, result.merged)
        val now = clock.now().toEpochMilliseconds()
        result.conflicts.forEach { c: Conflict ->
            q.addConflict(spec.name, remote.id, labelOf(result.merged ?: local ?: remoteData), c.fields, c.localValue, c.remoteValue, c.resolution, now)
        }
        if (result.merged == remoteData) {
            // Nothing left to send, unless an earlier send is still waiting for its answer.
            if (pending.mutation_id == null) q.removeOutbox(spec.name, remote.id)
        } else if (pending.mutation_id != null) {
            // The merged state must follow once the earlier send is answered.
            q.bumpGeneration(spec.name, remote.id)
        }
    }

    private fun writeLocal(spec: EntitySpec, id: String, data: JsonObject?) {
        if (data == null) codec.delete(spec, id) else codec.write(spec, data)
    }

    private fun labelOf(data: JsonObject?): String? =
        listOf("title", "name", "key").firstNotNullOfOrNull { (data?.get(it) as? JsonPrimitive)?.content }

    // endregion

    private fun notifyChanged() = driver.notifyListeners(*tables)

    private fun deviceId(): String = state(DeviceId) ?: Uuid.random().toString().also { put(DeviceId, it) }

    private fun state(key: String): String? = q.stateValue(key).executeAsOneOrNull()
    private fun put(key: String, value: String) = q.putState(key, value)
    private fun parse(text: String): JsonObject = SyncJson.parseToJsonElement(text) as JsonObject

    private suspend fun <T> io(block: () -> T): T = withContext(dispatchers.io) { block() }

    private companion object {
        const val Server = "server"
        const val Email = "email"
        const val UserId = "user_id"
        const val Token = "token"
        const val Cursor = "cursor"
        const val DeviceId = "device_id"
        const val Expired = "session_expired"
        const val PushBatch = 200
        const val MaxPushRounds = 50
    }
}
