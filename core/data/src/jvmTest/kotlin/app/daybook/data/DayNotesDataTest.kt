package app.daybook.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals

class DayNotesDataTest {
    private val db = inMemoryDatabase()
    private val settings = LocalSettingsRepository(db, testDispatchers)
    private val monday = LocalDate(2026, 12, 14)
    private val tuesday = LocalDate(2026, 12, 15)

    @Test fun aDayHasNoNoteUntilOneIsWritten() = runTest {
        assertEquals("", settings.dayNote(monday).first())
    }

    @Test fun eachDayKeepsItsOwnNote() = runTest {
        settings.setDayNote(monday, "Library until six.\nCall the tutor.")
        settings.setDayNote(tuesday, "Rest.")
        assertEquals("Library until six.\nCall the tutor.", settings.dayNote(monday).first())
        assertEquals("Rest.", settings.dayNote(tuesday).first())
    }

    @Test fun trailingSpaceIsTrimmedAndABlankNoteIsRemoved() = runTest {
        settings.setDayNote(monday, "Quiet day.  \n\n")
        assertEquals("Quiet day.", settings.dayNote(monday).first())
        settings.setDayNote(monday, "   ")
        assertEquals("", settings.dayNote(monday).first())
        assertEquals(null, db.settingQueries.selectValue("day_note:2026-12-14").executeAsOneOrNull())
    }

    @Test fun notesDoNotDisturbOtherSettings() = runTest {
        settings.setDisplayName("Sam")
        settings.setDayNote(monday, "Note")
        assertEquals("Sam", settings.displayName.first())
    }
}
