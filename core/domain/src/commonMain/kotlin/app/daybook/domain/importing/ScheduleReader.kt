package app.daybook.domain.importing

import kotlinx.datetime.DayOfWeek
import kotlinx.datetime.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * A class found in a schedule, before the user reviews it. Everything here is a reading
 * of the page, so every field can be wrong; [timesFromLayout] says the times were
 * measured from where the class sits in a grid rather than read as text, which is the
 * least sure reading and is shown as such.
 */
data class ScheduleClass(
    val title: String,
    val code: String?,
    val day: DayOfWeek,
    val start: LocalTime,
    val end: LocalTime,
    val location: String?,
    val timesFromLayout: Boolean = false,
)

/**
 * Reads the classes out of a timetable's text, page by page, as recognised on the
 * device. Two layouts are understood:
 *
 * - **A grid**: weekdays across the top, times down the side, each class a cell. A cell
 *   belongs to the day whose heading it sits under; its times are the ones written in it
 *   or, failing that, measured against the hour labels in the margin.
 * - **A list**: a weekday, then its classes a line each ("8:30–10:20 MAT101 Calculus, B-204"),
 *   or the weekday on each class's own line.
 *
 * Weekday names and times are read in English and French ("Mon", "lundi", "8:30 AM",
 * "8h30"). What isn't a time, a code or a room is the class's title.
 */
object ScheduleReader {

    fun read(pages: List<List<TextBlock>>): List<ScheduleClass> =
        pages.flatMap { readPage(it) }
            .distinctBy { listOf(it.title.lowercase(), it.day, it.start, it.end) }
            .sortedWith(compareBy({ it.day }, { it.start }))

    fun readPage(blocks: List<TextBlock>): List<ScheduleClass> {
        val clean = blocks.map { it.copy(text = it.text.trim()) }.filter { it.text.isNotEmpty() }
        val headers = dayHeaders(clean)
        return if (headers.size >= 2) readGrid(clean, headers) else readList(clean)
    }

    // region Grid

    private class Header(val day: DayOfWeek, val block: TextBlock)

    /**
     * Weekday headings laid out in a row, one per day. A heading is a block that is a
     * weekday's name alone, perhaps with a date ("Mon 9/8", "Lundi 8 sept.").
     */
    private fun dayHeaders(blocks: List<TextBlock>): List<Header> {
        val candidates = blocks.mapNotNull { block -> headingDay(block.text)?.let { Header(it, block) } }
        if (candidates.size < 2) return emptyList()
        // The headings share a row: keep the largest group whose centres line up.
        val tolerance = (candidates.map { it.block.height }.median() * 1.5f).coerceAtLeast(0.01f)
        val row = candidates
            .map { anchor -> candidates.filter { abs(it.block.centerY - anchor.block.centerY) <= tolerance } }
            .maxByOrNull { group -> group.distinctBy { it.day }.size }
            .orEmpty()
        return row.groupBy { it.day }.map { (_, same) -> same.minBy { it.block.y } }.sortedBy { it.block.centerX }
            .takeIf { headers -> headers.size >= 2 && headers.zipWithNext().all { (a, b) -> b.block.centerX - a.block.centerX > 0.02f } }
            .orEmpty()
    }

    private fun readGrid(blocks: List<TextBlock>, headers: List<Header>): List<ScheduleClass> {
        val headerBottom = headers.maxOf { it.block.bottom }
        val firstColumnLeft = headers.first().block.centerX - columnHalfWidth(headers, 0)
        // Hour labels down the margin, left of the first day: they turn a height on the page into a time.
        val labels = blocks.filter { it.y > headerBottom - 0.005f && it.right <= firstColumnLeft + 0.01f }
            // An hour is printed at the top of its row, as a cell's text starts at the top of its cell.
            .mapNotNull { block -> TimeText.single(block.text)?.let { block.y to it.minutes() } }
        val scale = TimeScale.fit(labels)

        val cells = blocks.filter { block ->
            block.y >= headerBottom - 0.002f &&
                block.centerX >= firstColumnLeft &&
                headers.none { it.block === block } &&
                TimeText.single(block.text) == null
        }
        return headers.indices.flatMap { index ->
            val header = headers[index]
            val half = columnHalfWidth(headers, index)
            val column = cells.filter { abs(it.centerX - header.block.centerX) <= half }.sortedBy { it.y }
            clusters(column).mapNotNull { cluster -> classFromCell(cluster, header.day, scale) }
        }
    }

    /** Half the distance to the nearest neighbouring heading: the column's reach either side. */
    private fun columnHalfWidth(headers: List<Header>, index: Int): Float {
        val x = headers[index].block.centerX
        val gaps = listOfNotNull(
            headers.getOrNull(index - 1)?.let { x - it.block.centerX },
            headers.getOrNull(index + 1)?.let { it.block.centerX - x },
        )
        return gaps.min() / 2
    }

    /**
     * Blocks of one column grouped into cells: lines close above one another belong to
     * the same class, unless a second time range starts a new one.
     */
    private fun clusters(column: List<TextBlock>): List<List<TextBlock>> {
        if (column.isEmpty()) return emptyList()
        val line = column.map { it.height }.median()
        val result = mutableListOf(mutableListOf(column.first()))
        for (block in column.drop(1)) {
            val current = result.last()
            val gap = block.y - current.maxOf { it.bottom }
            val secondTime = TimeText.range(block.text) != null && current.any { TimeText.range(it.text) != null }
            // A line with no title of its own (a room, a group) belongs to the class above it.
            val detailOnly = describe(block.text).title.isBlank() || ROOM_WORD.matches(block.text.trim())
            if ((gap > line * 0.9f && !detailOnly) || secondTime) result += mutableListOf(block) else current += block
        }
        return result
    }

    private fun classFromCell(cell: List<TextBlock>, day: DayOfWeek, scale: TimeScale?): ScheduleClass? {
        val text = cell.joinToString("\n") { it.text }
        val written = TimeText.range(text)
        val times = written?.let { it.start to it.end }
            ?: scale?.let { s ->
                val top = cell.minOf { it.y }
                val bottom = cell.maxOf { it.bottom }
                val start = s.minuteAt(top).roundTo(5)
                val end = s.minuteAt(bottom).roundTo(5).coerceAtLeast(start + 30)
                minuteTime(start)?.let { a -> minuteTime(end)?.let { b -> a to b } }
            }
            ?: return null
        val parts = describe(text.replace(written?.matched ?: "\u0000", " "))
        if (parts.title.isBlank()) return null
        return ScheduleClass(parts.title, parts.code, day, times.first, times.second, parts.location, timesFromLayout = written == null)
    }

    // endregion

    // region List

    /**
     * A list read line by line, top to bottom: a weekday sets the day for what follows,
     * a time range starts a class, and the lines after it (until the next time or day)
     * complete its title, code and room.
     */
    private fun readList(blocks: List<TextBlock>): List<ScheduleClass> {
        val lines = lines(blocks)
        val found = mutableListOf<ScheduleClass>()
        var day: DayOfWeek? = null
        var pending: Pair<TimeText.Range, StringBuilder>? = null
        var pendingDay: DayOfWeek? = null

        fun flush() {
            val (range, text) = pending ?: return
            val d = pendingDay ?: return
            val parts = describe(text.toString())
            if (parts.title.isNotBlank()) found += ScheduleClass(parts.title, parts.code, d, range.start, range.end, parts.location)
            pending = null
        }

        for (line in lines) {
            val leading = leadingDay(line)
            val rest = leading?.second ?: line
            if (leading != null) {
                flush()
                day = leading.first
            }
            val range = TimeText.range(rest)
            when {
                range != null -> {
                    flush()
                    pending = range to StringBuilder(rest.replace(range.matched, " "))
                    pendingDay = day
                }
                pending != null && leading == null -> pending!!.second.append('\n').append(rest)
            }
        }
        flush()
        return found
    }

    /** Blocks joined into lines: those whose middles share a height, read left to right. */
    private fun lines(blocks: List<TextBlock>): List<String> {
        val sorted = blocks.sortedBy { it.centerY }
        val rows = mutableListOf<MutableList<TextBlock>>()
        for (block in sorted) {
            val row = rows.lastOrNull()
            if (row != null && abs(row.first().centerY - block.centerY) < row.first().height * 0.6f) row += block else rows += mutableListOf(block)
        }
        return rows.map { row -> row.sortedBy { it.x }.joinToString(" ") { it.text } }
    }

    // endregion

    // region Words

    private class Parts(val title: String, val code: String?, val location: String?)

    /**
     * Splits a class's text into its course code, its room, and what's left: the title.
     * Codes look like "MAT101", "MATH 221", "201-NYA-05" or "INF1120"; rooms like
     * "B-204", "Room 210", "Local A-1234", "Salle 3.14".
     */
    private fun describe(text: String): Parts {
        var rest = text
        val code = CODE.find(rest)?.value?.trim()?.also { rest = rest.replaceFirst(it, " ") }
        val location = (ROOM_WORD.find(rest) ?: ROOM.find(rest))?.value?.trim()?.also { rest = rest.replaceFirst(it, " ") }
        val title = rest.lines()
            .map { line -> line.replace(NOISE, " ").replace(Regex("\\s+"), " ").trim(' ', '-', '–', '·', ',', '|', '/') }
            .filter { it.length >= 2 && it.any(Char::isLetter) && headingDay(it) == null }
            .maxByOrNull { line -> line.count(Char::isLetter) }
            .orEmpty()
        return Parts(title.ifBlank { code.orEmpty() }, code, location?.removePrefix("@")?.trim())
    }

    private val CODE = Regex("""\b(\d{3}-[A-Z0-9]{3}-[A-Z0-9]{2}|[A-Z]{2,5}[ -]?\d{3,4}[A-Z]?)\b""")
    private val ROOM_WORD = Regex("""(?i)\b(room|rm|salle|local|loc\.?|bldg|building|pavillon)\s*[:.]?\s*[A-Z0-9][\w.-]*""")
    private val ROOM = Regex("""\b[A-Z]{1,2}-?\d{1,2}[.-]?\d{2,3}\b""")
    private val NOISE = Regex("""(?i)\b(gr(ou)?p(e)?\.?\s*\d+|section\s*\d+|th[ée]orie|lecture|cours|lab(oratoire)?|tutorial|td|tp)\b""")

    /** The weekday a heading names, if the text is only that (with perhaps a date). */
    fun headingDay(text: String): DayOfWeek? {
        val words = normalize(text).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty() || words.size > 3) return null
        val day = DAY_NAMES[words.first()] ?: return null
        return day.takeIf { words.drop(1).all { w -> w.any(Char::isDigit) || w in MONTH_WORDS } }
    }

    /** A weekday at the start of a line, and the rest of the line. */
    private fun leadingDay(line: String): Pair<DayOfWeek, String>? {
        val match = Regex("""^\s*([\p{L}]+)\.?\s*[:,\-–]?\s*""").find(line) ?: return null
        val day = DAY_NAMES[normalize(match.groupValues[1])] ?: return null
        return day to line.substring(match.range.last + 1)
    }

    private fun normalize(text: String): String = text.lowercase()
        .map { FOLD[it] ?: it }.joinToString("")
        .replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    private val FOLD = mapOf('é' to 'e', 'è' to 'e', 'ê' to 'e', 'à' to 'a', 'â' to 'a', 'û' to 'u', 'ô' to 'o', 'î' to 'i', 'ç' to 'c')

    private val DAY_NAMES: Map<String, DayOfWeek> = buildMap {
        fun add(day: DayOfWeek, vararg names: String) = names.forEach { put(it, day) }
        add(DayOfWeek.MONDAY, "mon", "monday", "lun", "lundi", "mo", "lu")
        add(DayOfWeek.TUESDAY, "tue", "tues", "tuesday", "mar", "mardi", "tu")
        add(DayOfWeek.WEDNESDAY, "wed", "wednesday", "mer", "mercredi", "we", "me")
        add(DayOfWeek.THURSDAY, "thu", "thur", "thurs", "thursday", "jeu", "jeudi", "th", "je")
        add(DayOfWeek.FRIDAY, "fri", "friday", "ven", "vendredi", "fr", "ve")
        add(DayOfWeek.SATURDAY, "sat", "saturday", "sam", "samedi", "sa")
        add(DayOfWeek.SUNDAY, "sun", "sunday", "dim", "dimanche", "su", "di")
    }

    private val MONTH_WORDS = setOf(
        "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "sept", "oct", "nov", "dec",
        "janv", "fev", "fevr", "avr", "mai", "juin", "juil", "aout", "déc",
        "january", "february", "march", "april", "june", "july", "august", "september", "october", "november", "december",
        "janvier", "fevrier", "mars", "avril", "juillet", "septembre", "octobre", "novembre", "decembre",
    )

    // endregion
}

/** Times as schedules write them, in English and French. */
internal object TimeText {
    class Range(val start: LocalTime, val end: LocalTime, val matched: String)

    // "8:30", "08h30", "8h", "8.30", "8:30 AM", "8 pm"
    private const val TIME = """(\d{1,2})(?:\s*[:h.]\s*(\d{2})|\s*h(?!\d))?\s*(a\.?m\.?|p\.?m\.?)?"""
    private val single = Regex("""^\s*$TIME\s*$""", RegexOption.IGNORE_CASE)
    private val range = Regex("""(?<![\d:])$TIME\s*(?:-|–|—|to|à|a|au)\s*$TIME(?![\d])""", RegexOption.IGNORE_CASE)

    /** A block that is only a time ("8:00", "14h", "9 AM"): an hour label. */
    fun single(text: String): LocalTime? {
        val m = single.find(text) ?: return null
        if (m.groupValues[2].isEmpty() && m.groupValues[3].isEmpty() && !text.contains('h', ignoreCase = true)) return null
        return time(m.groupValues[1], m.groupValues[2], m.groupValues[3], null)
    }

    /** The first time range in [text] ("8:30-10:20", "8h30 à 10h20", "1-3 pm"). */
    fun range(text: String): Range? {
        for (m in range.findAll(text)) {
            val g = m.groupValues
            // "1-3 pm": a meridiem written once applies to both ends.
            val endMeridiem = g[6]
            val startMeridiem = g[3].ifEmpty { endMeridiem }
            // A bare "2-4" with no minutes, no h and no meridiem is too likely a date or a group.
            if (g[2].isEmpty() && g[5].isEmpty() && startMeridiem.isEmpty() && !m.value.contains('h', ignoreCase = true)) continue
            var start = time(g[1], g[2], startMeridiem, null) ?: continue
            val end = time(g[4], g[5], endMeridiem, start) ?: continue
            if (g[3].isEmpty() && endMeridiem.isNotEmpty() && start > end) start = time(g[1], g[2], "", null) ?: start
            if (end <= start) continue
            return Range(start, end, m.value)
        }
        return null
    }

    /**
     * Hour and minute to a time. Without a meridiem, an hour from 1 to 7 is afternoon
     * when it can't be morning: an end before its start, or a class at 3 o'clock.
     */
    private fun time(hourText: String, minuteText: String, meridiem: String, after: LocalTime?): LocalTime? {
        var hour = hourText.toIntOrNull() ?: return null
        val minute = minuteText.toIntOrNull() ?: 0
        if (minute > 59) return null
        val m = meridiem.lowercase().replace(".", "")
        when {
            m.startsWith("p") -> { if (hour > 12) return null; if (hour < 12) hour += 12 }
            m.startsWith("a") -> { if (hour > 12) return null; if (hour == 12) hour = 0 }
            after != null && hour < 12 && hour * 60 + minute <= after.minutes() && (hour + 12) * 60 + minute > after.minutes() -> hour += 12
            after == null && hour in 1..6 -> hour += 12
        }
        if (hour > 23) return null
        return LocalTime(hour, minute)
    }
}

/**
 * Where hours fall on a grid's page: a straight line through the hour labels' heights,
 * so a cell's top and bottom can be read as times.
 */
internal class TimeScale private constructor(private val slope: Float, private val intercept: Float) {
    fun minuteAt(y: Float): Int = (slope * y + intercept).roundToInt()

    companion object {
        /** A least-squares line through (height on page, minute of day); null if under two distinct labels. */
        fun fit(points: List<Pair<Float, Int>>): TimeScale? {
            val distinct = points.distinctBy { it.second }
            if (distinct.size < 2) return null
            val n = distinct.size
            val meanY = distinct.sumOf { it.first.toDouble() } / n
            val meanM = distinct.sumOf { it.second.toDouble() } / n
            val sxx = distinct.sumOf { (it.first - meanY) * (it.first - meanY) }
            if (sxx == 0.0) return null
            val sxy = distinct.sumOf { (it.first - meanY) * (it.second - meanM) }
            val slope = sxy / sxx
            if (slope <= 0) return null
            return TimeScale(slope.toFloat(), (meanM - slope * meanY).toFloat())
        }
    }
}

internal fun LocalTime.minutes(): Int = hour * 60 + minute

private fun minuteTime(minutes: Int): LocalTime? = if (minutes in 0 until 24 * 60) LocalTime(minutes / 60, minutes % 60) else null

private fun Int.roundTo(step: Int): Int = ((this + step / 2) / step) * step

private fun List<Float>.median(): Float = if (isEmpty()) 0f else sorted()[size / 2]
