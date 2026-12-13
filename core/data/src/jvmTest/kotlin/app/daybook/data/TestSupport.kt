package app.daybook.data

import app.daybook.data.db.DaybookDatabase
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

/** Real SQLite in memory, foreign keys on: tests run the actual schema and SQL. */
fun inMemoryDatabase(): DaybookDatabase = DaybookDatabase(createInMemoryDriver())

/** Fixed clock; with a [step] it moves forward on each read, so records get distinct times. */
class FakeClock(var now: Instant = Instant.parse("2026-12-12T10:00:00Z"), private val step: Duration = Duration.ZERO) : Clock {
    override fun now(): Instant = now.also { now += step }
    fun advance(by: Duration) { now += by }
}

val testDispatchers = AppDispatchers(UnconfinedTestDispatcher())
