package app.daybook.server

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.daybook.data.AppDispatchers
import app.daybook.data.LocalAssignmentRepository
import app.daybook.data.LocalCourseRepository
import app.daybook.data.LocalSettingsRepository
import app.daybook.data.LocalTaskRepository
import app.daybook.data.createInMemoryDriver
import app.daybook.data.db.DaybookDatabase
import app.daybook.data.sync.KtorSyncApi
import app.daybook.data.sync.SyncApi
import app.daybook.data.sync.SyncEngine
import app.daybook.data.sync.SyncException
import app.daybook.data.sync.syncHttpClient
import app.daybook.domain.model.Frequency
import app.daybook.domain.model.RecurrenceRule
import app.daybook.domain.planning.StudyPreferences
import app.daybook.domain.repository.ThemePreference
import app.daybook.domain.repository.add
import app.daybook.sync.Credentials
import app.daybook.sync.PullResponse
import app.daybook.sync.PushRequest
import app.daybook.sync.PushResponse
import app.daybook.sync.SyncCatalog
import io.ktor.client.HttpClient
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant

/**
 * The real sync client (SQLite, triggers, engine) on several "devices" against the real
 * server and PostgreSQL, with a transport that can fail the way networks do.
 *
 * Every test ends by syncing all devices and checking they hold exactly the same data.
 */
class EndToEndTest {
    // region Concurrent edits

    @Test fun editsToDifferentFieldsOfOneRecordBothSurvive() = e2e {
        val (a, b) = devices(2)
        val course = a.courses.add("Algebra")
        syncAll(a, b)

        val onB = b.courses.observe(course.id).first()!!
        a.courses.update(course.copy(name = "Linear Algebra"))
        b.courses.update(onB.copy(instructor = "Dr. Noether"))
        syncAll(a, b)

        val merged = a.courses.observe(course.id).first()!!
        assertEquals("Linear Algebra" to "Dr. Noether", merged.name to merged.instructor)
        assertTrue(a.conflicts().isEmpty() && b.conflicts().isEmpty(), "nothing was overruled")
        assertConverged(a, b)
    }

    @Test fun theSameFieldEditedTwiceKeepsTheFirstToReachTheServerAndRecordsTheOther() = e2e {
        val (a, b) = devices(2)
        val course = a.courses.add("Algebra")
        syncAll(a, b)

        a.courses.update(course.copy(name = "Algebra I"))
        b.courses.update(course.copy(name = "Algebra 101"))
        a.sync()
        b.sync()
        a.sync()

        assertEquals("Algebra I", b.courses.observe(course.id).first()!!.name)
        val conflict = b.conflicts().single()
        assertEquals("name", conflict.fields)
        assertTrue(conflict.local_value!!.contains("Algebra 101"), "the overruled edit is kept for the person to see")
        assertConverged(a, b)
    }

    @Test fun anEditBeatsAConcurrentDeletion() = e2e {
        val (a, b) = devices(2)
        val course = a.courses.add("Algebra")
        syncAll(a, b)

        a.courses.delete(course.id)
        b.courses.update(course.copy(name = "Algebra (kept)"))
        a.sync()
        b.sync()
        a.sync()

        assertEquals("Algebra (kept)", a.courses.observe(course.id).first()?.name, "brought back on the deleting device")
        assertConverged(a, b)
    }

    @Test fun deletingAParentRemovesChildrenAddedElsewhereMeanwhile() = e2e {
        val (a, b) = devices(2)
        val course = a.courses.add("Algebra")
        syncAll(a, b)

        a.courses.delete(course.id)
        b.assignments.add(course.id, "Problem set 3", LocalDate(2026, 12, 18))
        b.sync() // the new assignment reaches the server first...
        a.sync() // ...arrives at a device where its course is gone, and is removed there

        assertTrue(a.assignments.observeForCourse(course.id).first().isEmpty())
        b.sync()
        assertNull(b.courses.observe(course.id).first())
        assertTrue(b.assignments.observeForCourse(course.id).first().isEmpty())
        assertConverged(a, b)
    }

    @Test fun aRecurringTaskCompletedOnTwoDevicesMovesOnOnce() = e2e {
        val (a, b) = devices(2)
        val task = a.tasks.add("Water plants", LocalDate(2026, 12, 12))
        a.tasks.setRecurrence(task.id, RecurrenceRule(Frequency.Daily))
        a.tasks.addSubtask(task.id, "Balcony")
        syncAll(a, b)

        a.tasks.setCompleted(task.id, true)
        b.tasks.setCompleted(task.id, true)
        syncAll(a, b)

        val open = a.tasks.observeOpen().first()
        assertEquals(listOf(LocalDate(2026, 12, 13)), open.map { it.dueDate }, "one next occurrence, not two")
        assertEquals(listOf("Balcony"), open.single().subtasks.map { it.title })
        assertConverged(a, b)
    }

    @Test fun manyDevicesSyncingAtOnceConverge() = e2e {
        val all = devices(4)
        val shared = all[0].courses.add("Shared")
        syncAll(*all.toTypedArray())
        coroutineScope {
            all.mapIndexed { i, d ->
                async(Dispatchers.IO) {
                    repeat(5) { round ->
                        d.courses.add("Course $i.$round")
                        d.courses.update(d.courses.observe(shared.id).first()!!.copy(code = "D$i-$round"))
                        d.sync()
                    }
                }
            }.awaitAll()
        }
        syncAll(*all.toTypedArray())
        assertEquals(21, all[0].courses.observeAll().first().size)
        assertConverged(*all.toTypedArray())
    }

    // endregion

    // region Duplicates and interruptions

    @Test fun aPushWhoseResponseIsLostIsNotAppliedTwice() = e2e {
        val (a, b) = devices(2)
        a.courses.add("Algebra")
        a.api.loseNextPushResponse = true
        assertFailsWith<SyncException.Transient> { a.sync() }
        assertEquals(1, a.engine.pendingCount(), "still queued: the device can't know it arrived")

        a.sync() // resent with the same mutation id: the server answers Duplicate
        assertEquals(0, a.engine.pendingCount())
        assertTrue(a.conflicts().isEmpty(), "a lost response doesn't turn into a false conflict")
        assertEquals(1, serverRecords("course"))
        syncAll(a, b)
        assertConverged(a, b)
    }

    @Test fun editsMadeWhileAResponseWasLostStillGoThrough() = e2e {
        val (a, b) = devices(2)
        val course = a.courses.add("Algebra")
        a.api.loseNextPushResponse = true
        assertFailsWith<SyncException.Transient> { a.sync() }

        a.courses.update(course.copy(name = "Linear Algebra"))
        a.sync()
        assertEquals(0, a.engine.pendingCount())
        assertTrue(a.conflicts().isEmpty())
        syncAll(a, b)
        assertEquals("Linear Algebra", b.courses.observe(course.id).first()!!.name)
        assertConverged(a, b)
    }

    @Test fun anotherDeviceCanSeeAWriteBeforeItsAuthorHearsBack() = e2e {
        val (a, b) = devices(2)
        val course = a.courses.add("Algebra")
        a.api.loseNextPushResponse = true
        assertFailsWith<SyncException.Transient> { a.sync() }
        b.sync()
        b.courses.update(b.courses.observe(course.id).first()!!.copy(code = "MATH-101"))
        b.sync()

        a.courses.update(course.copy(name = "Linear Algebra"))
        a.sync()
        syncAll(a, b)
        val merged = a.courses.observe(course.id).first()!!
        assertEquals("Linear Algebra" to "MATH-101", merged.name to merged.code)
        assertTrue(a.conflicts().isEmpty())
        assertConverged(a, b)
    }

    @Test fun anInterruptedPullResumesWhereItStopped() = e2e {
        val (a, b) = devices(2)
        repeat(30) { a.courses.add("Course $it") }
        a.sync()

        b.api.pullPageSize = 10
        b.api.failPullAfter = 2 // the connection drops on the third page
        assertFailsWith<SyncException.Transient> { b.sync() }
        assertEquals(20, b.courses.observeAll().first().size, "the pages that arrived are kept")
        b.api.received = 0
        b.sync()
        assertEquals(10, b.api.received, "only the missing page is fetched again")
        assertConverged(a, b)
    }

    @Test fun aDeviceOfflineForLongCatchesUpBothWays() = e2e {
        val (a, b) = devices(2)
        val course = a.courses.add("Algebra")
        syncAll(a, b)

        b.api.offline = true
        repeat(3) { assertFailsWith<SyncException.Transient> { b.sync() } }
        repeat(700) { a.courses.add("Course $it") } // more than one page
        a.courses.update(course.copy(code = "MATH-1"))
        a.sync()
        b.courses.update(b.courses.observe(course.id).first()!!.copy(instructor = "Dr. Noether"))
        b.assignments.add(course.id, "Offline homework", LocalDate(2026, 12, 20))
        b.clock.advance(30.days)

        b.api.offline = false
        b.sync()
        a.sync()
        val merged = a.courses.observe(course.id).first()!!
        assertEquals("MATH-1" to "Dr. Noether", merged.code to merged.instructor)
        assertEquals(1, a.assignments.observeForCourse(course.id).first().size)
        assertConverged(a, b)
    }

    @Test fun aServerThatLostItsHistoryGetsEverythingBack() = e2e {
        val (a) = devices(1)
        repeat(3) { a.courses.add("Course $it") }
        a.sync()
        // Restored from an old backup: this device's cursor is ahead of the server.
        TestDatabase.source.transaction {
            it.update("DELETE FROM records")
            it.update("DELETE FROM mutations")
            it.update("UPDATE users SET last_seq = 0")
        }
        a.sync()
        assertEquals(3, serverRecords("course"))
        val fresh = device("fresh")
        fresh.signIn(create = false)
        fresh.sync()
        assertConverged(a, fresh)
    }

    // endregion

    // region Clocks, accounts, settings

    @Test fun wrongClocksDecideNothing() = e2e {
        val (a, b) = devices(2)
        b.clock.now = Instant.parse("2031-01-01T00:00:00Z") // years ahead
        val course = a.courses.add("Algebra")
        syncAll(a, b)

        b.courses.update(course.copy(name = "From the future"))
        a.courses.update(course.copy(name = "From the present"))
        a.sync()
        b.sync()
        a.sync()
        // The server saw a's edit first; b's timestamp being later doesn't matter.
        assertEquals("From the present", b.courses.observe(course.id).first()!!.name)
        assertConverged(a, b)
    }

    @Test fun studyPreferencesSyncButTheThemeStaysOnTheDevice() = e2e {
        val (a, b) = devices(2)
        a.settings.setTheme(ThemePreference.Light)
        a.settings.setStudyPreferences(StudyPreferences(sessionMinutes = 40))
        syncAll(a, b)
        assertEquals(40, b.settings.studyPreferences.first().sessionMinutes)
        assertNotEquals(ThemePreference.Light, b.settings.theme.first())
        assertConverged(a, b)
    }

    @Test fun dataFromBeforeSigningInIsUploaded() = e2e {
        val a = device("a")
        val b = device("b")
        a.courses.add("Made offline, before any account")
        b.courses.add("Made on the other device")
        a.signIn(create = true)
        b.signIn(create = false)
        syncAll(a, b)
        assertEquals(2, a.courses.observeAll().first().size)
        assertConverged(a, b)
    }

    @Test fun anEndedSessionKeepsChangesUntilSignedInAgain() = e2e {
        val (a, b) = devices(2)
        a.courses.add("Algebra")
        TestDatabase.source.transaction { it.update("DELETE FROM sessions") } // revoked everywhere
        assertFailsWith<SyncException.Unauthorized> { a.sync() }
        a.engine.endSession()
        assertEquals(1, a.engine.pendingCount())

        a.signIn(create = false)
        a.sync()
        b.signIn(create = false)
        syncAll(a, b)
        assertEquals(1, b.courses.observeAll().first().size)
        assertConverged(a, b)
    }

    // endregion

    // region Harness

    private class Device(val name: String, val api: FaultyApi, val clock: TestClock) {
        val driver: SqlDriver = createInMemoryDriver()
        val db = DaybookDatabase(driver)
        private val dispatchers = AppDispatchers(Dispatchers.IO)
        val courses = LocalCourseRepository(db, clock, dispatchers)
        val assignments = LocalAssignmentRepository(db, clock, dispatchers)
        val tasks = LocalTaskRepository(db, clock, dispatchers, TimeZone.UTC)
        val settings = LocalSettingsRepository(db, dispatchers)
        val engine = SyncEngine(db, driver, api, clock, dispatchers, deviceName = name)

        suspend fun sync() = engine.sync()
        suspend fun signIn(create: Boolean) = engine.signIn("http://localhost", "ada@example.com", "correct horse", create)
        fun conflicts() = db.syncQueries.conflicts(100).executeAsList()
    }

    private class E2E(val http: HttpClient) {
        val made = mutableListOf<Device>()

        fun device(name: String) = Device(name, FaultyApi(KtorSyncApi(syncHttpClient(http))), TestClock()).also { made += it }

        suspend fun devices(n: Int): List<Device> = (1..n).map { i ->
            device("device $i").also { it.signIn(create = i == 1) }
        }

        suspend fun syncAll(vararg devices: Device) {
            // Twice round: the last device's changes reach the first on the second pass.
            repeat(2) { devices.forEach { it.sync() } }
        }

        fun serverRecords(entity: String): Int = TestDatabase.source.transaction { c ->
            c.queryOne("SELECT count(*) FROM records WHERE entity = ? AND NOT deleted", entity) { it.getInt(1) }!!
        }

        suspend fun assertConverged(vararg devices: Device) {
            syncAll(*devices)
            devices.forEach { assertEquals(0, it.engine.pendingCount(), "${it.name} has nothing left to send") }
            val first = dump(devices.first().driver)
            devices.drop(1).forEach { assertEquals(first, dump(it.driver), "${it.name} matches ${devices.first().name}") }
        }

        /** Every synced row, in a stable order. */
        private fun dump(driver: SqlDriver): Map<String, List<String>> = SyncCatalog.entities.associate { spec ->
            val only = spec.syncedKeys?.let { keys -> " WHERE key IN (${keys.joinToString { "'$it'" }})" }.orEmpty()
            val columns = driver.executeQuery(null, "PRAGMA table_info(${spec.name})", { c ->
                QueryResult.Value(buildList { while (c.next().value) add(c.getString(1)!!) })
            }, 0).value
            spec.name to driver.executeQuery(
                null,
                "SELECT ${columns.joinToString { "quote($it)" }} FROM ${spec.name}$only ORDER BY ${spec.keyColumns.joinToString()}",
                { c -> QueryResult.Value(buildList { while (c.next().value) add(columns.indices.joinToString("|") { c.getString(it).orEmpty() }) }) },
                0,
            ).value
        }
    }

    private fun e2e(block: suspend E2E.() -> Unit) = testApplication {
        TestDatabase.reset()
        application { daybookServer(testDependencies()) }
        E2E(createClient { }).block()
    }

    /** A clock each device sets for itself; it ticks so records get distinct times. */
    private class TestClock(var now: Instant = Instant.parse("2026-12-12T10:00:00Z")) : Clock {
        override fun now(): Instant = now.also { now += 1.milliseconds }
        fun advance(by: Duration) { now += by }
    }

    /** The network between a device and the server, and the ways it fails. */
    private class FaultyApi(private val real: SyncApi) : SyncApi {
        var offline = false
        /** The push reaches the server and is applied, but the answer never arrives. */
        var loseNextPushResponse = false
        var pullPageSize: Int? = null
        /** Pages that get through before the connection drops; null: no drop. */
        var failPullAfter: Int? = null
        /** Records received from pulls. */
        var received = 0

        private fun check() {
            if (offline) throw SyncException.Transient("offline")
        }

        override suspend fun register(server: String, credentials: Credentials) = check().let { real.register(server, credentials) }
        override suspend fun login(server: String, credentials: Credentials) = check().let { real.login(server, credentials) }
        override suspend fun logout(server: String, token: String) = check().let { real.logout(server, token) }

        override suspend fun push(server: String, token: String, request: PushRequest): PushResponse {
            check()
            val response = real.push(server, token, request)
            if (loseNextPushResponse) {
                loseNextPushResponse = false
                throw SyncException.Transient("connection reset")
            }
            return response
        }

        override suspend fun pull(server: String, token: String, since: Long, limit: Int): PullResponse {
            check()
            failPullAfter?.let {
                if (it == 0) {
                    failPullAfter = null
                    throw SyncException.Transient("connection reset")
                }
                failPullAfter = it - 1
            }
            return real.pull(server, token, since, pullPageSize ?: limit).also { received += it.changes.size }
        }
    }

    // endregion
}
