package app.daybook.prototypes.academic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.fullName
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.minuteOfDay
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

private const val FIRST_HOUR = 8
private const val LAST_HOUR = 20

private data class Block(
    val start: LocalTime,
    val end: LocalTime,
    val title: String,
    val detail: String,
    val cloth: Color,
    val study: Boolean,
    val exam: Boolean,
    val short: String,
    val place: String?,
    var lane: Int = 0,
    var lanes: Int = 1,
)

private fun blocksOn(data: SampleData, d: LocalDate): List<Block> {
    val ev = data.eventsOn(d).filter { it.start != null }.map { e ->
        val short = if (e.kind == EventKind.Exam) e.title else data.course(e.courseId)?.code?.substringBefore(" ") ?: e.title
        Block(e.start!!, e.end!!, e.title, span(e.start!!, e.end!!), Ac.cloth(data.course(e.courseId)?.colorIndex), false, e.kind == EventKind.Exam, short, e.location)
    }
    val st = data.planOn(d).map { s ->
        Block(s.start, s.end, s.title, span(s.start, s.end), Ac.cloth(data.course(s.courseId)?.colorIndex), true, false, s.title, "part ${s.part} of ${s.parts}")
    }
    val all = (ev + st).sortedBy { it.start }
    // Lay overlapping blocks side by side, cluster by cluster.
    var i = 0
    while (i < all.size) {
        var j = i
        var clusterEnd = all[i].end
        val laneEnds = mutableListOf<LocalTime>()
        while (j < all.size && (j == i || all[j].start < clusterEnd)) {
            val b = all[j]
            val lane = laneEnds.indexOfFirst { it <= b.start }.let { if (it == -1) { laneEnds += b.end; laneEnds.size - 1 } else { laneEnds[it] = b.end; it } }
            b.lane = lane
            if (b.end > clusterEnd) clusterEnd = b.end
            j++
        }
        for (k in i until j) all[k].lanes = laneEnds.size
        i = j
    }
    return all
}

@Composable
fun WeekPage(data: SampleData) {
    val compact = LocalCompact.current
    val first = data.weekDays.first()
    val last = data.weekDays.last()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                Txt("${first.day} to ${last.day} ${last.month.fullName}", T.display(compact))
                VSpace(if (compact) 4.dp else 6.dp)
                val reading = data.events.firstOrNull { it.start == null && it.date in data.weekDays }
                Txt("Week ${word(data.termWeek)} of the term." + (reading?.let { " ${it.title} on ${it.date.dayOfWeek.fullName}." } ?: ""), T.lede(compact))
            }
            Column(horizontalAlignment = Alignment.End) {
                Row(verticalAlignment = Alignment.Bottom) {
                    listOf("Day", "Week", "Month", "Term").forEach {
                        HSpace(if (compact) 16.dp else 20.dp)
                        TextAction(it, style = T.body(compact).c(Ac.Ink2), active = it == "Week")
                    }
                }
                VSpace(if (compact) 10.dp else 12.dp)
                Row(verticalAlignment = Alignment.Bottom) {
                    TextAction("← Week ${data.termWeek - 1}", style = T.meta(compact))
                    HSpace(18.dp)
                    TextAction("This week", style = T.meta(compact).c(Ac.Ink), active = false)
                    HSpace(18.dp)
                    TextAction("Week ${data.termWeek + 1} →", style = T.meta(compact))
                }
            }
        }
        VSpace(if (compact) 14.dp else 22.dp)
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                WeekGrid(data, Modifier.weight(1f))
                VSpace(8.dp)
                Legend(data)
            }
            if (!compact) {
                HSpace(40.dp)
                WeekMargin(data, Modifier.width(250.dp).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun WeekGrid(data: SampleData, modifier: Modifier) {
    val compact = LocalCompact.current
    val gutter = if (compact) 50.dp else 56.dp
    val days = data.weekDays
    Column(modifier.fillMaxWidth()) {
        // Day heads
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(gutter))
            days.forEach { d ->
                val isToday = d == data.today
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Txt(d.day.toString(), T.display(compact).copy(fontSize = if (compact) 24.sp else 27.sp, lineHeight = 30.sp, color = if (isToday) Ac.Burgundy else Ac.Ink).tnum())
                        HSpace(7.dp)
                        Txt(d.dayOfWeek.shortName, T.meta(compact).c(if (isToday) Ac.Burgundy else Ac.Ink2), Modifier.padding(bottom = 3.dp))
                    }
                }
            }
        }
        VSpace(4.dp)
        HRule(Ac.RuleStrong)
        // Deadlines and all-day entries, set like a line of marginal notes over each day.
        Row(Modifier.fillMaxWidth().height(if (compact) 26.dp else 42.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("due", T.small(compact).italic(), Modifier.width(gutter))
            days.forEach { d ->
                val items = data.events.filter { it.date == d && it.start == null }.map { it.title } +
                    data.assignments.filter { it.due.date == d && !it.isExam }.map { "\u2020 ${it.title.substringBefore(":")},${if (compact) " " else "\n"}${it.due.time.hhmm()}" }
                Txt(items.joinToString("; "), T.meta(compact).c(Ac.Ink).copy(fontSize = if (compact) 13.sp else 14.sp, lineHeight = 17.sp).tnum(), Modifier.weight(1f).padding(start = 8.dp, end = 4.dp), maxLines = if (compact) 1 else 2)
            }
        }
        HRule(Ac.Rule)
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            val hours = LAST_HOUR - FIRST_HOUR
            val hourH = maxHeight / hours
            val colW = (maxWidth - gutter) / 7
            fun y(t: LocalTime): Dp = hourH * ((t.minuteOfDay - FIRST_HOUR * 60) / 60f)
            val todayIdx = days.indexOf(data.today)
            Canvas(Modifier.fillMaxSize()) {
                val g = gutter.toPx()
                val cw = colW.toPx()
                // weekend ground
                drawRect(Ac.PaperDeep, Offset(g + 5 * cw, 0f), androidx.compose.ui.geometry.Size(2 * cw, size.height))
                for (h in 0..hours) {
                    val yy = (hourH * h).toPx().coerceAtMost(size.height - 1f)
                    drawLine(if (h == 0 || h == hours) Ac.RuleStrong else Ac.Rule, Offset(g, yy), Offset(size.width, yy), 1f)
                }
                for (c in 0..7) {
                    val x = (g + c * cw).coerceAtMost(size.width - 1f)
                    drawLine(Ac.Rule, Offset(x, 0f), Offset(x, size.height), 1f)
                }
            }
            val now = data.now.time
            for (h in FIRST_HOUR until LAST_HOUR) {
                if (todayIdx >= 0 && kotlin.math.abs(now.minuteOfDay - h * 60) <= 20) continue
                Txt("${h.toString().padStart(2, '0')}:00", T.small(compact).copy(textAlign = TextAlign.End),
                    Modifier.width(gutter - 10.dp).offset(y = hourH * (h - FIRST_HOUR) - if (h == FIRST_HOUR) 0.dp else 9.dp))
            }
            days.forEachIndexed { di, d ->
                blocksOn(data, d).forEach { b ->
                    val x = gutter + colW * di + 2.dp
                    val laneW = (colW - 4.dp) / b.lanes
                    WeekBlock(b, d < data.today || (d == data.today && b.end <= now),
                        Modifier.offset(x = x + laneW * b.lane, y = y(b.start) + 1.dp).size(laneW - if (b.lanes > 1) 2.dp else 0.dp, y(b.end) - y(b.start) - 2.dp))
                }
            }
            if (todayIdx >= 0) {
                val ny = y(now)
                Box(Modifier.offset(x = gutter + colW * todayIdx, y = ny - 1.dp).size(colW, 2.dp).background(Ac.Burgundy))
                Box(Modifier.offset(x = gutter, y = ny).size(colW * 7, 1.dp).background(Ac.Burgundy.copy(alpha = 0.25f)))
                Txt(now.hhmm(), T.small(compact).c(Ac.Burgundy).copy(textAlign = TextAlign.End, fontWeight = FontWeight.Medium), Modifier.width(gutter - 10.dp).offset(y = ny - 9.dp))
            }
        }
    }
}

@Composable
private fun WeekBlock(b: Block, past: Boolean, modifier: Modifier) {
    val compact = LocalCompact.current
    val (src, hovered) = rememberHover()
    BoxWithConstraints(modifier.clipToBounds().background(
        if (b.study) Ac.Paper.copy(alpha = 0.9f) else b.cloth.copy(alpha = if (hovered) 0.24f else 0.14f)
    ).press(src) {}) {
        val two = maxHeight >= (if (compact) 31.dp else 36.dp)
        val three = maxHeight >= (if (compact) 46.dp else 54.dp)
        val narrow = maxWidth < 84.dp
        Row(Modifier.fillMaxSize()) {
            ClothMark(if (past) b.cloth.copy(alpha = 0.5f) else b.cloth, Modifier.fillMaxHeight(), hollow = b.study, width = 3.dp)
            Column(Modifier.padding(start = 5.dp, end = 3.dp, top = 1.dp)) {
                val ink = if (past) Ac.Ink2 else Ac.Ink
                val title = (if (b.exam && !narrow) "\u2021 " else "") + (if (narrow) b.short else b.title)
                Txt(title, T.body(compact).copy(
                    fontSize = if (narrow) 13.sp else if (compact) 13.5.sp else 14.5.sp, lineHeight = if (compact) 15.sp else 17.sp,
                    color = if (b.exam) Ac.Burgundy else ink,
                    fontStyle = if (b.study || hovered) FontStyle.Italic else FontStyle.Normal,
                    fontWeight = if (b.study) FontWeight.Normal else FontWeight.Medium,
                ))
                val ds = T.small(compact).copy(fontSize = if (compact) 12.5.sp else 13.sp, lineHeight = if (compact) 14.sp else 16.sp, color = if (past) Ac.Ink3 else Ac.Ink2)
                if (two) Txt(if (narrow) b.start.hhmm() else b.detail, ds)
                if (three && b.place != null) Txt(b.place, ds.italic())
            }
        }
    }
}

@Composable
private fun Legend(data: SampleData) {
    val compact = LocalCompact.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        data.courses.forEach { c ->
            Box(Modifier.size(7.dp, 12.dp).background(Ac.cloth(c.colorIndex)))
            HSpace(6.dp)
            Txt(c.code, T.small(compact).c(Ac.Ink2))
            HSpace(16.dp)
        }
        HSpace(8.dp)
        Txt("Solid rule: a class or appointment. Broken rule: planned study. † deadline, ‡ examination.", T.small(compact).italic(), Modifier.weight(1f))
    }
}

@Composable
private fun WeekMargin(data: SampleData, modifier: Modifier) {
    val compact = LocalCompact.current
    Column(modifier) {
        SectionHead(null, "Due this week")
        VSpace(4.dp)
        data.assignments.filter { it.due.date in data.weekDays }.sortedBy { it.due }.forEach { a ->
            val c = data.course(a.courseId)
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Txt(if (a.isExam) "‡" else "†", T.body(compact).c(Ac.GreenText), Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Txt(a.title, T.body(compact), maxLines = 2)
                    Txt("${a.due.date.dayOfWeek.fullName}, ${a.due.time.hhmm()}; ${c?.code}" + if (a.submitted) "; submitted" else "",
                        T.meta(compact).tnum())
                }
            }
            HRule()
        }
        VSpace(26.dp)
        SectionHead(null, "Study planned")
        VSpace(4.dp)
        val byCourse = data.plan.groupBy { it.courseId }
        data.courses.forEach { c ->
            val min = byCourse[c.id].orEmpty().sumOf { minutesBetween(it.start, it.end) }
            val n = byCourse[c.id].orEmpty().size
            Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(7.dp, 12.dp).background(Ac.cloth(c.colorIndex)))
                HSpace(9.dp)
                Txt(c.code, T.figure(compact).c(Ac.Ink), Modifier.weight(1f))
                Txt(plural(n, "session"), T.meta(compact), Modifier.width(86.dp))
                Txt(dur(min), T.figure(compact).c(Ac.Ink).copy(textAlign = TextAlign.End), Modifier.width(56.dp))
            }
            HRule()
        }
        val total = data.plan.sumOf { minutesBetween(it.start, it.end) }
        Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt("in all", T.meta(compact), Modifier.weight(1f))
            Txt(dur(total), T.figure(compact).c(Ac.Ink).copy(textAlign = TextAlign.End, fontWeight = FontWeight.Medium), Modifier.width(80.dp))
        }
    }
}
