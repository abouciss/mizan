package app.daybook.prototypes.archive

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Assignment
import app.daybook.prototypes.Course
import app.daybook.prototypes.PrototypeFonts
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.fullName
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate

/* Japanese Archive: tokens. Warm paper, sumi ink in four tones, one vermilion. */

object Ink {
    val Paper = Color(0xFFF3EEE3)
    /** A slightly deeper sheet: selection, the filled catalogue card. */
    val Sheet = Color(0xFFEAE3D3)
    val Sumi = Color(0xFF1E1C19)
    val Ink2 = Color(0xFF4A463F)
    val Ink3 = Color(0xFF847D70)
    val Ink4 = Color(0xFFB4AC9C)
    /** Hairline rules between entries. */
    val Rule = Color(0xFFD7CEBD)
    /** Structural rules: masthead, column dividers. */
    val RuleStrong = Color(0xFF2E2B27)
    /** The one accent: now, overdue, the active item. */
    val Vermilion = Color(0xFFC23E26)

    /** Course inks, by Course.colorIndex: indigo, umber, pine, plum. */
    private val courseInks = listOf(
        Color(0xFF3E5776),
        Color(0xFF8E6436),
        Color(0xFF4F6A4A),
        Color(0xFF7C5370),
    )
    fun course(index: Int?): Color = if (index == null) Ink3 else courseInks[index % courseInks.size]
    fun course(c: Course?): Color = course(c?.colorIndex)
    /** A flat wash of a course ink laid on paper (no transparency stacking). */
    fun wash(c: Color, amount: Float = 0.11f): Color = Color(
        red = Paper.red + (c.red - Paper.red) * amount,
        green = Paper.green + (c.green - Paper.green) * amount,
        blue = Paper.blue + (c.blue - Paper.blue) * amount,
    )
}

object Type {
    val Mincho = PrototypeFonts.ShipporiMincho
    val Gothic = PrototypeFonts.ZenKakuGothic
    val Mono = PrototypeFonts.PlexMono

    /** Spaced small capitals for field labels and section keys. Pass upper-case text. */
    fun label(color: Color = Ink.Ink3, size: TextUnit = 9.5.sp) =
        TextStyle(fontFamily = Gothic, fontWeight = FontWeight.Medium, fontSize = size, letterSpacing = 1.3.sp, color = color)

    fun meta(color: Color = Ink.Ink3, size: TextUnit = 11.sp) =
        TextStyle(fontFamily = Gothic, fontWeight = FontWeight.Normal, fontSize = size, lineHeight = size * 1.35f, color = color)

    fun metaMedium(color: Color = Ink.Ink2, size: TextUnit = 11.sp) =
        TextStyle(fontFamily = Gothic, fontWeight = FontWeight.Medium, fontSize = size, color = color)

    fun body(color: Color = Ink.Sumi, size: TextUnit = 13.5.sp) =
        TextStyle(fontFamily = Mincho, fontWeight = FontWeight.Normal, fontSize = size, lineHeight = size * 1.45f, color = color)

    fun bodyStrong(color: Color = Ink.Sumi, size: TextUnit = 13.5.sp) =
        TextStyle(fontFamily = Mincho, fontWeight = FontWeight.SemiBold, fontSize = size, lineHeight = size * 1.4f, color = color)

    fun title(size: TextUnit = 26.sp, color: Color = Ink.Sumi) =
        TextStyle(fontFamily = Mincho, fontWeight = FontWeight.SemiBold, fontSize = size, lineHeight = size * 1.25f, color = color)

    /** The large catalogue numeral heading each folio. */
    fun numeral(size: TextUnit = 40.sp, color: Color = Ink.Ink4) =
        TextStyle(fontFamily = Mincho, fontWeight = FontWeight.Normal, fontSize = size, lineHeight = size, color = color)

    /** Archival reference numbers. */
    fun ref(color: Color = Ink.Ink3, size: TextUnit = 9.5.sp) =
        TextStyle(fontFamily = Mono, fontWeight = FontWeight.Normal, fontSize = size, letterSpacing = 0.2.sp, color = color)
}

/** True below ~1300dp: narrower index column, tighter rows, fewer secondary entries. */
val LocalCompact = staticCompositionLocalOf { false }

/* Formatting, phrased for this direction. */

fun LocalDate.shortDate() = "${dayOfWeek.shortName} $day ${month.shortName}"
fun LocalDate.longDate() = "${dayOfWeek.fullName} $day ${month.fullName} $year"

/** "T.08": a task's catalogue number from its id. */
fun Task.ref(): String = "T." + id.filter { it.isDigit() }.padStart(2, '0')

/** "HIST140.02": course code plus the item's place in that course's coursework. */
fun SampleData.ref(a: Assignment): String {
    val code = course(a.courseId)?.code?.replace(" ", "") ?: "—"
    val n = assignmentsOf(a.courseId).indexOf(a) + 1
    return "$code.${n.toString().padStart(2, '0')}"
}

fun duration(min: Int): String = when {
    min <= 0 -> "0m"
    min < 60 -> "${min}m"
    min % 60 == 0 -> "${min / 60}h"
    else -> "${min / 60}h ${min % 60}m"
}
