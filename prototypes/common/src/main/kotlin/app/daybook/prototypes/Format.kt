package app.daybook.prototypes

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.Month

/* Plain formatting helpers. Directions are free to phrase things their own way. */

fun LocalTime.hhmm(): String = "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"
val LocalTime.minuteOfDay: Int get() = hour * 60 + minute

fun minutesText(minutes: Int): String = when {
    minutes < 60 -> "${minutes}m"
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes / 60}h ${minutes % 60}m"
}

val DayOfWeek.shortName: String get() = name.take(3).lowercase().replaceFirstChar { it.uppercase() }
val DayOfWeek.fullName: String get() = name.lowercase().replaceFirstChar { it.uppercase() }
val Month.shortName: String get() = name.take(3).lowercase().replaceFirstChar { it.uppercase() }
val Month.fullName: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

/** ISO week number (weeks start on Monday; week 1 holds the first Thursday). */
fun LocalDate.isoWeek(): Int {
    val thursday = minusDays(dayOfWeek.ordinal).plusDays(3)
    return (thursday.dayOfYear - 1) / 7 + 1
}

/** "Today", "Tomorrow", "Yesterday", a weekday within the week either side, else "12 Nov". */
fun LocalDate.relativeTo(today: LocalDate): String {
    val diff = toEpochDays() - today.toEpochDays()
    return when {
        diff == 0L -> "Today"
        diff == 1L -> "Tomorrow"
        diff == -1L -> "Yesterday"
        diff in 2..6 -> dayOfWeek.shortName
        else -> "$day ${month.shortName}"
    }
}
