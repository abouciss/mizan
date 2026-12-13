package app.daybook.prototypes.academic

import app.daybook.prototypes.fullName
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.minuteOfDay
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.LocalTime

/* Phrasing in the voice of a carefully edited record: full words where there is room, figures for figures. */

fun LocalDate.longName(): String = "${dayOfWeek.fullName} $day ${month.fullName}"
fun LocalDate.mediumName(): String = "${dayOfWeek.shortName} $day ${month.shortName}"
fun LocalDate.dayMonth(): String = "$day ${month.shortName}"

fun LocalDateTime.dueText(today: LocalDate): String {
    val d = date.toEpochDays() - today.toEpochDays()
    val day = when (d) {
        0L -> "today"
        1L -> "tomorrow"
        in 2L..6L -> date.dayOfWeek.fullName
        else -> date.mediumName()
    }
    return "$day, ${time.hhmm()}"
}

fun span(a: LocalTime, b: LocalTime) = "${a.hhmm()}–${b.hhmm()}"
fun minutesBetween(a: LocalTime, b: LocalTime) = b.minuteOfDay - a.minuteOfDay

fun dur(min: Int): String = when {
    min < 60 -> "$min min"
    min % 60 == 0 -> "${min / 60} h"
    else -> "${min / 60} h ${min % 60}"
}

private val words = listOf("no", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen")
fun word(n: Int) = words.getOrElse(n) { n.toString() }
fun Word(n: Int) = word(n).replaceFirstChar { it.uppercase() }
fun plural(n: Int, one: String, many: String = one + "s") = "${word(n)} ${if (n == 1) one else many}"

private val romans = listOf("i", "ii", "iii", "iv", "v", "vi", "vii", "viii", "ix", "x")
fun roman(n: Int) = romans.getOrElse(n - 1) { n.toString() }

fun joinProse(parts: List<String>): String = when (parts.size) {
    0 -> ""
    1 -> parts[0]
    2 -> "${parts[0]} and ${parts[1]}"
    else -> parts.dropLast(1).joinToString(", ") + " and " + parts.last()
}
