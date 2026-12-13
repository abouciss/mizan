package app.daybook.sync

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MergeTest {
    private val task = SyncCatalog["task"]!!
    private val event = SyncCatalog["calendar_event"]!!

    private fun row(vararg pairs: Pair<String, Any?>) = JsonObject(
        pairs.associate { (k, v) ->
            k to when (v) {
                null -> JsonNull
                is Number -> JsonPrimitive(v)
                else -> JsonPrimitive(v.toString())
            }
        },
    )

    private val base = row("id" to "t1", "title" to "Essay", "priority" to 0, "due_date" to "2026-12-18", "due_time" to null, "created_at" to 100, "updated_at" to 100)

    @Test fun agreementNeedsNoResolution() {
        val same = row("id" to "t1", "title" to "Essay!", "priority" to 0, "due_date" to "2026-12-18", "due_time" to null, "created_at" to 100, "updated_at" to 200)
        assertEquals(MergeResult(same, emptyList()), mergeRecords(task, base, same, same))
        assertEquals(MergeResult(null, emptyList()), mergeRecords(task, base, null, null))
    }

    @Test fun editsToDifferentFieldsCombine() {
        val local = base.with("title" to "Essay draft", "updated_at" to 300)
        val remote = base.with("priority" to 3, "updated_at" to 200)
        val r = mergeRecords(task, base, local, remote)
        assertEquals(base.with("title" to "Essay draft", "priority" to 3, "updated_at" to 300), r.merged)
        assertTrue(r.conflicts.isEmpty())
    }

    @Test fun theSameFieldChangedTwiceKeepsTheServerValueAndReportsTheOther() {
        val local = base.with("title" to "Mine")
        val remote = base.with("title" to "Theirs")
        val r = mergeRecords(task, base, local, remote)
        assertEquals("Theirs", (r.merged!!["title"] as JsonPrimitive).content)
        assertEquals(listOf(Conflict("title", "Mine", "Theirs", "Changed on both devices; kept the other device's value.")), r.conflicts)
    }

    @Test fun groupedFieldsMoveTogether() {
        // Here the date moved; there the time did. Mixing them would give a time nobody chose.
        val local = base.with("due_date" to "2026-12-20")
        val remote = base.with("due_time" to 600)
        val r = mergeRecords(task, base, local, remote)
        assertEquals(JsonPrimitive("2026-12-18"), r.merged!!["due_date"])
        assertEquals(JsonPrimitive(600), r.merged!!["due_time"])
        assertEquals("due_date,due_time", r.conflicts.single().fields)
    }

    @Test fun anEditBeatsADeletionEitherWay() {
        val edited = base.with("title" to "Kept")
        val deletedHere = mergeRecords(task, base, null, edited)
        assertEquals(edited, deletedHere.merged)
        assertEquals("record", deletedHere.conflicts.single().fields)

        val deletedThere = mergeRecords(task, base, edited, null)
        assertEquals(edited, deletedThere.merged)
        assertEquals("record", deletedThere.conflicts.single().fields)
    }

    @Test fun aDeletionOfSomethingUnchangedStands() {
        assertEquals(MergeResult(null, emptyList()), mergeRecords(task, base, null, base.with("updated_at" to 999)))
        assertEquals(MergeResult(null, emptyList()), mergeRecords(task, base, base, null))
    }

    @Test fun withoutABaseEveryDifferenceIsAConflictTheServerWins() {
        // Two devices created the same record (a stable, derived id) independently.
        val local = base.with("title" to "A", "created_at" to 50, "updated_at" to 50)
        val remote = base.with("title" to "B", "created_at" to 70, "updated_at" to 70)
        val r = mergeRecords(task, null, local, remote)
        assertEquals(base.with("title" to "B", "created_at" to 50, "updated_at" to 70), r.merged)
        assertEquals(1, r.conflicts.size)
    }

    @Test fun clocksDecideNothing() {
        // The local device's clock is years ahead; its edit still loses the field conflict.
        val local = base.with("title" to "Future", "updated_at" to 9_999_999_999)
        val remote = base.with("title" to "Present", "updated_at" to 150)
        val r = mergeRecords(task, base, local, remote)
        assertEquals(JsonPrimitive("Present"), r.merged!!["title"])
        assertEquals(JsonPrimitive(9_999_999_999), r.merged!!["updated_at"])
    }

    @Test fun anOlderClientNeverErasesColumnsItDoesNotKnow() {
        // The older client's row has no prep_minutes column at all.
        val b = row("id" to "e1", "title" to "Exam", "prep_minutes" to 60)
        val local = row("id" to "e1", "title" to "Final exam")
        val r = mergeRecords(event, b, local, b)
        assertEquals(row("id" to "e1", "prep_minutes" to 60, "title" to "Final exam"), r.merged)
        assertTrue(r.conflicts.isEmpty())
        // But a value explicitly cleared to null is a change.
        val cleared = mergeRecords(event, b, row("id" to "e1", "title" to "Exam", "prep_minutes" to null), b)
        assertEquals(JsonNull, cleared.merged!!["prep_minutes"])
    }

    private fun JsonObject.with(vararg pairs: Pair<String, Any?>) = JsonObject(this + row(*pairs))
}
