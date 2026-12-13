package app.daybook.data.sync

import app.cash.sqldelight.Query
import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import app.cash.sqldelight.db.SqlDriver
import app.daybook.data.AppDispatchers
import app.daybook.data.db.DaybookDatabase
import app.daybook.domain.repository.SyncAccount
import app.daybook.domain.repository.SyncAccountInfo
import app.daybook.domain.repository.SyncConflictInfo
import app.daybook.domain.repository.SyncSignInException
import app.daybook.domain.repository.SyncStatus
import app.daybook.sync.SyncCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Clock
import kotlin.time.Instant

/** [SyncAccount] for the app: the engine, run in the background by a [SyncScheduler]. */
class SyncController(
    private val engine: SyncEngine,
    private val database: DaybookDatabase,
    private val driver: SqlDriver,
    private val dispatchers: AppDispatchers,
    clock: Clock,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) : SyncAccount {
    private val scheduler = SyncScheduler(
        runner = engine,
        scope = scope,
        clock = clock,
    )
    private val _account = MutableStateFlow<SyncAccountInfo?>(null)
    private val localChanges = Query.Listener { scheduler.localChange() }

    override val status: StateFlow<SyncStatus> = scheduler.status
    override val account: Flow<SyncAccountInfo?> = _account

    override val conflicts: Flow<List<SyncConflictInfo>> =
        database.syncQueries.conflicts(100).asFlow().mapToList(dispatchers.io).map { rows ->
            rows.map { r ->
                SyncConflictInfo(
                    what = listOfNotNull(entityLabel(r.entity), r.label).joinToString(": "),
                    fields = r.fields,
                    localValue = r.local_value,
                    remoteValue = r.remote_value,
                    resolution = r.resolution,
                    at = Instant.fromEpochMilliseconds(r.detected_at),
                )
            }
        }

    /** Starts background sync and listens for local changes. Call once at app start. */
    fun start() {
        driver.addListener(*SyncCatalog.entities.map { it.name }.toTypedArray(), listener = localChanges)
        scope.launch { refreshAccount() }
        scheduler.start()
    }

    override suspend fun signIn(server: String, email: String, password: String, createAccount: Boolean) {
        try {
            engine.signIn(server, email, password, createAccount)
        } catch (e: SyncException.Refused) {
            throw SyncSignInException(e.message ?: "Couldn't sign in.")
        } catch (e: SyncException.Transient) {
            throw SyncSignInException("Can't reach $server. Check the address and your connection.")
        }
        refreshAccount()
        scheduler.requestSync()
    }

    override suspend fun signOut() {
        engine.signOut()
        refreshAccount()
        scheduler.requestSync() // publishes the signed-out status
    }

    override fun syncNow() = scheduler.requestSync()

    override suspend fun clearConflicts() { withContext(dispatchers.io) { database.syncQueries.clearConflicts() } }

    private suspend fun refreshAccount() {
        _account.value = engine.account()?.let { SyncAccountInfo(it.server, it.email, it.token != null) }
    }

    private fun entityLabel(entity: String): String = when (entity) {
        "course" -> "Course"
        "task", "task_series", "subtask" -> "Task"
        "assignment" -> "Assignment"
        "calendar_event", "event_exception" -> "Event"
        "study_session" -> "Study session"
        "setting" -> "Setting"
        else -> entity
    }
}
