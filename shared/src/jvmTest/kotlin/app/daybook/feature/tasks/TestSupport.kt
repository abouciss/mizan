package app.daybook.feature.tasks

import app.daybook.data.AppDispatchers
import app.daybook.data.LocalTaskRepository
import app.daybook.data.createInMemoryDriver
import app.daybook.data.db.DaybookDatabase
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.datetime.TimeZone
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** Real SQLite in memory: tests exercise the actual schema and SQL, no mocks. */
fun inMemoryDatabase(): DaybookDatabase = DaybookDatabase(createInMemoryDriver())

/** Fixed clock; with a [step] it moves forward on each read, so records get distinct times. */
class FakeClock(var now: Instant = Instant.parse("2026-12-12T10:00:00Z"), private val step: Duration = Duration.ZERO) : Clock {
    override fun now(): Instant = now.also { now += step }
    fun advance(by: Duration) { now += by }
}

fun repository(database: DaybookDatabase, clock: Clock, io: CoroutineDispatcher) =
    LocalTaskRepository(database, clock, AppDispatchers(io), TimeZone.UTC)
