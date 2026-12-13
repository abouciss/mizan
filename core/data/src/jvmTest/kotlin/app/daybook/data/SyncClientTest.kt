package app.daybook.data

import app.daybook.data.db.DaybookDatabase
import app.daybook.data.sync.SyncException
import app.daybook.data.sync.SyncRunner
import app.daybook.data.sync.SyncScheduler
import app.daybook.data.sync.retryDelay
import app.daybook.domain.planning.StudyPreferences
import app.daybook.domain.repository.SyncStatus
import app.daybook.domain.repository.ThemePreference
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ChangeCaptureTest {
    private val driver = createInMemoryDriver()
    private val db = DaybookDatabase(driver)
    private val clock = FakeClock()
    private val courses = LocalCourseRepository(db, clock, testDispatchers)
    private val assignments = LocalAssignmentRepository(db, clock, testDispatchers)
    private val settings = LocalSettingsRepository(db, testDispatchers)

    private fun outbox() = db.syncQueries.outbox(0, 100).executeAsList().map { "${it.entity}:${it.entity_id}" to it.generation }

    @Test fun everyLocalChangeIsQueuedOncePerRecord() = runTest {
        val course = courses.add("Algebra")
        courses.update(course.copy(name = "Linear Algebra"))
        courses.setArchived(course.id, true)
        assertEquals(listOf("course:${course.id}" to 3L), outbox(), "three changes, one entry: the latest state is what gets sent")
    }

    @Test fun cascadedDeletionsAreQueuedToo() = runTest {
        val course = courses.add("Algebra")
        val assignment = assignments.add(course.id, "Problem set", LocalDate(2026, 12, 18))
        db.syncQueries.removeOutbox("course", course.id)
        db.syncQueries.removeOutbox("assignment", assignment.id)
        courses.delete(course.id)
        assertEquals(setOf("course:${course.id}", "assignment:${assignment.id}"), outbox().map { it.first }.toSet())
    }

    @Test fun changesFromTheServerAreNotSentBack() = runTest {
        db.syncQueries.beginApplying()
        courses.add("Arrived from another device")
        db.syncQueries.endApplying()
        assertTrue(outbox().isEmpty())
        courses.add("Made here")
        assertEquals(1, outbox().size)
    }

    @Test fun onlySharedSettingsAreQueued() = runTest {
        settings.setTheme(ThemePreference.Light)
        assertTrue(outbox().isEmpty(), "the theme belongs to the device")
        settings.setStudyPreferences(StudyPreferences(sessionMinutes = 40))
        assertEquals(listOf("setting:study_preferences" to 1L), outbox())
    }

    @Test fun aReplacingWriteDoesNotWipeAChangeAwaitingItsAnswer() = runTest {
        // Settings are saved with INSERT OR REPLACE; inside a trigger that policy would
        // override INSERT OR IGNORE and reset the outbox row, losing the sent mutation.
        settings.setStudyPreferences(StudyPreferences(sessionMinutes = 40))
        db.syncQueries.markSent("m1", 0, false, "{}", "setting", "study_preferences")
        settings.setStudyPreferences(StudyPreferences(sessionMinutes = 45))
        val row = db.syncQueries.outboxEntry("setting", "study_preferences").executeAsOne()
        assertEquals("m1" to 2L, row.mutation_id to row.generation)
        assertEquals(1L, row.sent_generation, "so the newer change is sent after the answer")
    }
}

class RetryDelayTest {
    @Test fun doublesFromTwoSecondsUpToFiveMinutesWithJitter() {
        val random = Random(42)
        (1..30).forEach { n ->
            val ceiling = minOf(300_000L, 2_000L shl (n - 1).coerceAtMost(20))
            repeat(20) {
                val d = retryDelay(n, random).inWholeMilliseconds
                assertTrue(d in ceiling / 2..ceiling, "retry $n waited $d ms")
            }
        }
        assertTrue(retryDelay(1, Random(1)) <= 2.seconds)
        assertTrue(retryDelay(1_000, Random(1)) <= 5.minutes, "no overflow after very long outages")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class SyncSchedulerTest {
    private class FakeRunner : SyncRunner {
        var signedIn = true
        var pending = 0
        /** Failures of the local database, outside sync itself. */
        var pendingCountFailures = 0
        var runs = 0
        val failures = ArrayDeque<Exception>()
        var expired = false
        override suspend fun isSignedIn() = signedIn
        override suspend fun sessionExpired() = expired
        override suspend fun pendingCount(): Int {
            if (pendingCountFailures > 0) {
                pendingCountFailures--
                throw IllegalStateException("database is locked")
            }
            return pending
        }
        override suspend fun sync() {
            runs++
            failures.removeFirstOrNull()?.let { throw it }
            pending = 0
        }
        override suspend fun endSession() {
            signedIn = false
            expired = true
        }
    }

    private fun TestScope.virtualClock() = object : Clock {
        override fun now() = Instant.fromEpochMilliseconds(testScheduler.currentTime)
    }

    private fun TestScope.scheduler(runner: FakeRunner) =
        SyncScheduler(runner, backgroundScope, virtualClock(), Random(0), debounce = 1.5.seconds, interval = 1.minutes)
            .also { it.start(); runCurrent() }

    @Test fun syncsAtStartThenEveryMinute() = runTest {
        val runner = FakeRunner()
        val s = scheduler(runner)
        assertEquals(1, runner.runs)
        assertIs<SyncStatus.Synced>(s.status.value)
        advanceTimeBy(60.5.seconds)
        assertEquals(2, runner.runs)
    }

    @Test fun aBurstOfEditsIsSentOnceShortlyAfter() = runTest {
        val runner = FakeRunner()
        val s = scheduler(runner)
        repeat(5) {
            runner.pending++
            s.localChange()
            advanceTimeBy(200)
        }
        assertEquals(1, runner.runs, "still settling")
        advanceTimeBy(2.seconds)
        assertEquals(2, runner.runs)
    }

    @Test fun failuresBackOffAndRecover() = runTest {
        val runner = FakeRunner()
        repeat(3) { runner.failures += SyncException.Transient("offline") }
        val s = scheduler(runner)
        val offline = assertIs<SyncStatus.Offline>(s.status.value)
        assertTrue(offline.retryAt > virtualClock().now())

        advanceTimeBy(2.1.seconds) // first retry within 2s
        assertEquals(2, runner.runs)
        runner.pending = 1
        s.localChange() // edits while offline don't hammer the server
        advanceTimeBy(1.seconds)
        assertEquals(2, runner.runs)

        advanceTimeBy(10.seconds) // second (≤4s) and third (≤8s) retries
        assertEquals(4, runner.runs)
        assertIs<SyncStatus.Synced>(s.status.value)
    }

    @Test fun anEndedSessionStopsSyncingUntilSignedInAgain() = runTest {
        val runner = FakeRunner()
        runner.failures += SyncException.Unauthorized("expired")
        val s = scheduler(runner)
        assertIs<SyncStatus.NeedsSignIn>(s.status.value)
        advanceTimeBy(10.minutes)
        assertEquals(1, runner.runs, "no retries against a dead session")

        runner.signedIn = true
        s.requestSync()
        runCurrent()
        assertEquals(2, runner.runs)
        assertIs<SyncStatus.Synced>(s.status.value)
    }

    @Test fun aLocalDatabaseErrorDoesNotStopBackgroundSync() = runTest {
        val runner = FakeRunner().apply { pendingCountFailures = 1 }
        val s = scheduler(runner)
        assertIs<SyncStatus.Offline>(s.status.value, "reported and retried, not fatal")
        advanceTimeBy(2.1.seconds)
        assertEquals(1, runner.runs)
        assertIs<SyncStatus.Synced>(s.status.value)
        advanceTimeBy(60.seconds)
        assertEquals(2, runner.runs, "still running on schedule")
    }

    @Test fun signedOutDoesNothing() = runTest {
        val runner = FakeRunner().apply { signedIn = false }
        val s = scheduler(runner)
        advanceTimeBy(10.minutes)
        assertEquals(0, runner.runs)
        assertEquals(SyncStatus.SignedOut, s.status.value)
    }
}
