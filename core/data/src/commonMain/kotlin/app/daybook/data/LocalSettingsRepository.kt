package app.daybook.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.daybook.data.db.DaybookDatabase
import app.daybook.domain.repository.SettingsRepository
import app.daybook.domain.planning.StudyPreferences
import app.daybook.domain.planning.StudyWindow
import app.daybook.domain.planning.validateStudyPreferences
import app.daybook.domain.repository.ThemePreference
import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.isoDayNumber
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate

class LocalSettingsRepository(database: DaybookDatabase, private val dispatchers: AppDispatchers) : SettingsRepository {
    private val queries = database.settingQueries

    /** Dark is the default: the app is designed dark-first. */
    override val theme: Flow<ThemePreference> =
        queries.selectValue(KEY_THEME).asFlow().mapToOneOrNull(dispatchers.io)
            .map { stored -> ThemePreference.entries.firstOrNull { it.name == stored } ?: ThemePreference.Dark }

    override suspend fun setTheme(theme: ThemePreference): Unit = withContext(dispatchers.io) {
        queries.put(KEY_THEME, theme.name)
    }

    override val studyPreferences: Flow<StudyPreferences> =
        queries.selectValue(KEY_STUDY).asFlow().mapToOneOrNull(dispatchers.io)
            .map { stored -> stored?.let(::decodeStudyPreferences) ?: StudyPreferences() }

    override suspend fun setStudyPreferences(preferences: StudyPreferences): Unit = withContext(dispatchers.io) {
        validateStudyPreferences(preferences)
        queries.put(KEY_STUDY, encodeStudyPreferences(preferences))
    }

    override val displayName: Flow<String> =
        queries.selectValue(KEY_NAME).asFlow().mapToOneOrNull(dispatchers.io).map { it.orEmpty() }

    override suspend fun setDisplayName(name: String): Unit = withContext(dispatchers.io) {
        queries.put(KEY_NAME, name.trim().take(MAX_NAME))
    }

    override fun dayNote(date: LocalDate): Flow<String> =
        queries.selectValue(noteKey(date)).asFlow().mapToOneOrNull(dispatchers.io).map { it.orEmpty() }

    override suspend fun setDayNote(date: LocalDate, text: String): Unit = withContext(dispatchers.io) {
        val note = text.trimEnd().take(MAX_NOTE)
        if (note.isBlank()) queries.remove(noteKey(date)) else queries.put(noteKey(date), note)
    }

    private fun noteKey(date: LocalDate) = "$KEY_NOTE_PREFIX$date"

    override val timerState: Flow<String?> = queries.selectValue(KEY_TIMER).asFlow().mapToOneOrNull(dispatchers.io)

    override suspend fun setTimerState(encoded: String?): Unit = withContext(dispatchers.io) {
        if (encoded == null) queries.remove(KEY_TIMER) else queries.put(KEY_TIMER, encoded)
    }

    private companion object {
        /** One setting per day, "day_note:2026-12-13". Not in sync's catalogue, so it stays on the device. */
        const val KEY_NOTE_PREFIX = "day_note:"
        /** The running study timer. Not synced: it belongs to the device it runs on. */
        const val KEY_TIMER = "study_timer"
        const val MAX_NOTE = 4000
        const val KEY_NAME = "display_name"
        const val MAX_NAME = 40
        const val KEY_THEME = "theme"
        const val KEY_STUDY = "study_preferences"
    }
}

/*
 * Study preferences as one setting: "session=50;min=25;break=10;buffer=10;daily=240;
 * item=120;hours=1@540-720+840-1080,2@,..." where hours lists ISO weekdays, each with
 * its windows in minutes after midnight (none after "@" means no study that day).
 * Decoding is forgiving: a field that is missing or unreadable keeps its default.
 */

internal fun encodeStudyPreferences(p: StudyPreferences): String {
    val hours = DayOfWeek.entries.joinToString(",") { day ->
        "${day.isoDayNumber}@" + p.hours[day].orEmpty().joinToString("+") { "${it.startMinute}-${it.endMinute}" }
    }
    return "session=${p.sessionMinutes};min=${p.minSessionMinutes};break=${p.breakMinutes};buffer=${p.eventBufferMinutes};" +
        "daily=${p.dailyLimitMinutes};item=${p.itemDailyLimitMinutes};hours=$hours"
}

internal fun decodeStudyPreferences(text: String): StudyPreferences {
    val fields = text.split(";").mapNotNull { part ->
        val i = part.indexOf('=')
        if (i <= 0) null else part.substring(0, i) to part.substring(i + 1)
    }.toMap()
    val d = StudyPreferences()
    fun int(key: String, default: Int) = fields[key]?.toIntOrNull() ?: default
    val hours = fields["hours"]?.let { decodeHours(it) } ?: d.hours
    return StudyPreferences(
        hours = hours,
        sessionMinutes = int("session", d.sessionMinutes),
        minSessionMinutes = int("min", d.minSessionMinutes),
        breakMinutes = int("break", d.breakMinutes),
        eventBufferMinutes = int("buffer", d.eventBufferMinutes),
        dailyLimitMinutes = int("daily", d.dailyLimitMinutes),
        itemDailyLimitMinutes = int("item", d.itemDailyLimitMinutes),
    ).takeIf { runCatching { validateStudyPreferences(it) }.isSuccess } ?: d.copy(hours = hours)
}

private fun decodeHours(text: String): Map<DayOfWeek, List<StudyWindow>>? = runCatching {
    text.split(",").filter { it.isNotBlank() }.associate { entry ->
        val (day, windows) = entry.split("@", limit = 2)
        DayOfWeek(day.toInt()) to windows.split("+").filter { it.isNotBlank() }.map { w ->
            val (s, e) = w.split("-")
            StudyWindow(s.toInt(), e.toInt())
        }
    }.filterValues { it.isNotEmpty() }
}.getOrNull()
