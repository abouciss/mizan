package app.daybook.data

import app.daybook.data.db.DaybookDatabase
import app.daybook.data.sync.RowCodec
import app.daybook.sync.SyncCatalog
import app.daybook.sync.SyncJson
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Records synced from a newer version of the app can hold values this version doesn't
 * know. They must degrade, not break every screen that lists them.
 */
class ForwardCompatibilityTest {
    private val driver = createInMemoryDriver()
    private val db = DaybookDatabase(driver)
    private val codec = RowCodec(driver)
    private val clock = FakeClock()

    private fun arrive(entity: String, json: String) {
        db.syncQueries.beginApplying()
        codec.write(SyncCatalog[entity]!!, SyncJson.parseToJsonElement(json) as JsonObject)
        db.syncQueries.endApplying()
    }

    @Test fun aTaskRepeatingInAWayThisVersionDoesNotKnowStillLoads() = runTest {
        arrive("task_series", """{"id":"s1","frequency":"Hourly","repeat_interval":1,"weekdays":"","start_date":"2026-12-12","created_at":1}""")
        arrive("task_series", """{"id":"s2","frequency":"Weekly","repeat_interval":1,"weekdays":"1,9","start_date":"2026-12-12","created_at":1}""")
        arrive("task", """{"id":"t1","title":"Stretch","due_date":"2026-12-12","created_at":1,"updated_at":1,"priority":0,"series_id":"s1","occurrence_date":"2026-12-12"}""")
        arrive("task", """{"id":"t2","title":"Review","due_date":"2026-12-12","created_at":1,"updated_at":1,"priority":0,"series_id":"s2","occurrence_date":"2026-12-12"}""")
        arrive("task", """{"id":"t3","title":"Ordinary","created_at":1,"updated_at":1,"priority":0}""")

        val tasks = LocalTaskRepository(db, clock, testDispatchers, kotlinx.datetime.TimeZone.UTC).observeOpen().first()
        assertEquals(setOf("Stretch", "Review", "Ordinary"), tasks.map { it.title }.toSet())
        assertNull(tasks.first { it.id == "t1" }.recurrence, "shown as a one-off rather than failing")
        assertNull(tasks.first { it.id == "t2" }.recurrence)
    }

    @Test fun anEventRepeatingInAWayThisVersionDoesNotKnowShowsOnItsDate() = runTest {
        arrive("calendar_event", """{"id":"e1","title":"Standup","kind":"Meeting","date":"2026-12-14","start_minute":540,"end_minute":555,"frequency":"Hourly","repeat_interval":1,"weekdays":"","created_at":1,"updated_at":1}""")
        arrive("calendar_event", """{"id":"e2","title":"Seminar","kind":"Class","date":"2026-12-15","frequency":"Weekly","repeat_interval":0,"weekdays":"","created_at":1,"updated_at":1}""")

        val calendar = LocalCalendarRepository(db, clock, testDispatchers, kotlinx.datetime.TimeZone.UTC)
        val occurrences = calendar.observeOccurrences(LocalDate(2026, 12, 14), LocalDate(2026, 12, 20)).first()
        assertEquals(listOf("Standup" to LocalDate(2026, 12, 14), "Seminar" to LocalDate(2026, 12, 15)), occurrences.map { it.title to it.occurrenceDate })
    }
}
