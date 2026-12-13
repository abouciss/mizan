package app.daybook.prototypes.archive

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.fullName
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.isoWeek
import app.daybook.prototypes.minuteOfDay
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate

/* 02 Week */

@Composable
fun WeekScreen(data: SampleData) {
    var view by remember { mutableStateOf("Week") }
    ArchivePage(data, Section.Week, index = { WeekIndex(data) }) {
        val compact = LocalCompact.current
        Column(Modifier.fillMaxSize()) {
            val days = data.weekDays
            val first = days.first(); val last = days.last()
            Row(Modifier.fillMaxWidth().bottomRule(Ink.RuleStrong).padding(bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
                Txt("${first.day} – ${last.day} ${last.month.fullName} ${last.year}", Type.title(if (compact) 20.sp else 23.sp))
                Spacer(Modifier.width(14.dp))
                Txt("ISO week ${first.isoWeek()}  ·  term week ${data.termWeek}", Type.meta(Ink.Ink3, 11.sp), Modifier.padding(bottom = 4.dp))
                Spacer(Modifier.weight(1f))
                Row(Modifier.padding(bottom = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("Day", "Week", "Month", "Term").forEach {
                        TextAction(it, active = view == it, style = Type.body(Ink.Ink2, 13.sp)) { view = it }
                        Spacer(Modifier.width(if (compact) 14.dp else 18.dp))
                    }
                    Box(Modifier.padding(horizontal = 6.dp).width(1.dp).height(14.dp).background(Ink.Rule))
                    Spacer(Modifier.width(if (compact) 12.dp else 18.dp))
                    StepAction("Previous", left = true)
                    Spacer(Modifier.width(16.dp))
                    TextAction("This week", style = Type.body(Ink.Ink2, 13.sp))
                    Spacer(Modifier.width(16.dp))
                    StepAction("Next", left = false)
                }
            }
            Spacer(Modifier.height(2.dp))
            WeekGrid(data, Modifier.weight(1f).fillMaxWidth())
        }
    }
}

@Composable
private fun StepAction(text: String, left: Boolean) {
    val i = interaction {}
    val color = if (i.hovered) Ink.Sumi else Ink.Ink2
    Row(i.modifier, verticalAlignment = Alignment.CenterVertically) {
        if (left) { Chevron(true, color); Spacer(Modifier.width(6.dp)) }
        Txt(text, Type.body(color, 13.sp))
        if (!left) { Spacer(Modifier.width(6.dp)); Chevron(false, color) }
    }
}

@Composable
private fun ColumnScope.WeekIndex(data: SampleData) {
    val compact = LocalCompact.current
    FolioHead(Section.Week)
    Label("Term week ${data.termWeek} of ${data.termWeeks}")
    Spacer(Modifier.height(7.dp))
    TermRegister(data.termWeek, data.termWeeks, cell = if (compact) 7.dp else 9.dp, gap = if (compact) 3.dp else 4.dp)
    Spacer(Modifier.height(if (compact) 18.dp else 24.dp))
    Label("Courses")
    Spacer(Modifier.height(6.dp))
    data.courses.forEach { c ->
        Row(Modifier.fillMaxWidth().height(if (compact) 21.dp else 23.dp), verticalAlignment = Alignment.CenterVertically) {
            Mark(MarkKind.Swatch, color = Ink.course(c), size = 9.dp)
            Spacer(Modifier.width(8.dp))
            Txt(c.code, Type.metaMedium(Ink.Sumi, 10.5.sp), Modifier.width(62.dp))
            Txt(c.name, Type.meta(Ink.Ink3, 10.5.sp), Modifier.weight(1f))
        }
    }
    Spacer(Modifier.height(if (compact) 18.dp else 24.dp))
    Label("Key")
    Spacer(Modifier.height(6.dp))
    KeyRow("Class, lab, discussion") {
        Box(Modifier.size(16.dp, 10.dp).background(Ink.wash(Ink.Ink2, 0.12f)).leftRule(Ink.Ink2, 2.dp))
    }
    KeyRow("Planned study") { Mark(MarkKind.Study, color = Ink.Ink2, size = 14.dp) }
    KeyRow("Appointment") { Box(Modifier.size(16.dp, 10.dp).background(Ink.Sheet).leftRule(Ink.Ink3, 2.dp)) }
    KeyRow("Examination") { Mark(MarkKind.Exam, color = Ink.Sumi, size = 9.dp) }
    KeyRow("Coursework due") { Mark(MarkKind.Deadline, color = Ink.Sumi, size = 9.dp) }
    KeyRow("Now") { Box(Modifier.size(16.dp, 1.dp).background(Ink.Vermilion)) }
    Spacer(Modifier.height(if (compact) 18.dp else 24.dp))
    Label("The week in figures")
    Spacer(Modifier.height(2.dp))
    val classes = data.events.count { it.kind in setOf(EventKind.Class, EventKind.Lab, EventKind.Section) }
    val studyMin = data.plan.sumOf { it.end.minuteOfDay - it.start.minuteOfDay }
    val dueCount = data.assignments.count { !it.submitted && it.due.date in data.weekDays }
    Field("Meetings", "$classes", keyWidth = 72.dp, valueStyle = Type.body(size = 12.5.sp))
    Field("Study", "${data.plan.size} sessions", keyWidth = 72.dp, valueStyle = Type.body(size = 12.5.sp), note = "${duration(studyMin)} planned")
    Field("Due", "$dueCount items", keyWidth = 72.dp, valueStyle = Type.body(size = 12.5.sp))
}

@Composable
private fun KeyRow(text: String, mark: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().height(19.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) { mark() }
        Txt(text, Type.meta(Ink.Ink2, 10.5.sp))
    }
}

private class Strip(val title: String, val time: String?, val mark: MarkKind?, val color: Color)

private fun SampleData.stripOn(date: LocalDate): List<Strip> {
    val allDay = eventsOn(date).filter { it.start == null }.map { Strip(it.title, null, null, Ink.Ink2) }
    val due = assignments.filter { !it.submitted && !it.isExam && it.due.date == date }.map {
        Strip(it.title.substringBefore(':'), it.due.time.hhmm(), MarkKind.Deadline, Ink.course(course(it.courseId)))
    }
    return allDay + due
}

@Composable
private fun WeekGrid(data: SampleData, modifier: Modifier) {
    val compact = LocalCompact.current
    var selected by remember { mutableStateOf<String?>(null) }
    BoxWithConstraints(modifier) {
        val gutter = 44.dp
        val colW = (maxWidth - gutter) / 7
        val headH = if (compact) 46.dp else 52.dp
        val stripH = if (compact) 36.dp else 40.dp
        val fromH = 8; val toH = 20
        val gridTop = headH + stripH
        val hourH = (maxHeight - gridTop - 4.dp) / (toH - fromH)
        fun y(min: Int): Dp = gridTop + hourH * ((min - fromH * 60) / 60f)
        val todayIdx = data.weekDays.indexOf(data.today)
        val now = data.now.time.minuteOfDay

        Canvas(Modifier.fillMaxSize()) {
            val gx = gutter.toPx()
            // today's column, a slightly deeper sheet
            if (todayIdx >= 0) drawRect(Ink.Sheet.copy(alpha = 0.55f), Offset(gx + colW.toPx() * todayIdx, 0f), Size(colW.toPx(), size.height))
            for (h in fromH..toH) {
                val yy = y(h * 60).toPx()
                drawLine(Ink.Rule, Offset(gx - 6.dp.toPx(), yy), Offset(size.width, yy), 1.dp.toPx())
                if (h < toH) {
                    val hy = y(h * 60 + 30).toPx()
                    drawLine(Ink.Rule, Offset(gx, hy), Offset(size.width, hy), 1.dp.toPx(),
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(1.dp.toPx(), 4.dp.toPx())))
                }
            }
            // strip and header rules
            drawLine(Ink.Rule, Offset(gx, headH.toPx()), Offset(size.width, headH.toPx()), 1.dp.toPx())
            for (d in 0..7) {
                val x = gx + colW.toPx() * d
                drawLine(if (d == 0) Ink.RuleStrong else Ink.Rule, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            }
            if (todayIdx >= 0) drawRect(Ink.Vermilion, Offset(gx + colW.toPx() * todayIdx, 0f), Size(colW.toPx(), 2.dp.toPx()))
        }
        for (h in fromH until toH) {
            Txt("${h.toString().padStart(2, '0')}:00", Type.meta(Ink.Ink3, 10.sp), Modifier.offset(0.dp, y(h * 60) + 2.dp))
        }
        Txt("ALL DAY", Type.label(Ink.Ink4, 7.5.sp), Modifier.offset(0.dp, headH + 6.dp))
        Txt("& DUE", Type.label(Ink.Ink4, 7.5.sp), Modifier.offset(0.dp, headH + 16.dp))

        data.weekDays.forEachIndexed { i, date ->
            val x = gutter + colW * i
            val isToday = i == todayIdx
            // head
            Row(Modifier.offset(x + 10.dp, 10.dp).width(colW - 14.dp), verticalAlignment = Alignment.Bottom) {
                Txt(date.day.toString(), Type.title(if (compact) 20.sp else 23.sp, if (isToday) Ink.Vermilion else Ink.Sumi))
                Spacer(Modifier.width(7.dp))
                Txt(date.dayOfWeek.shortName.uppercase(), Type.label(if (isToday) Ink.Vermilion else Ink.Ink3, 9.sp), Modifier.padding(bottom = 4.dp))
                if (isToday) {
                    Spacer(Modifier.weight(1f))
                    Txt("today", Type.meta(Ink.Vermilion, 10.sp), Modifier.padding(bottom = 3.dp))
                }
            }
            // all-day and due strip
            Column(Modifier.offset(x + 8.dp, headH + 5.dp).width(colW - 14.dp)) {
                data.stripOn(date).take(2).forEach { s ->
                    Row(Modifier.height(15.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (s.mark != null) Mark(s.mark, color = s.color, size = 7.dp)
                        else Box(Modifier.size(7.dp, 2.dp).background(s.color))
                        Spacer(Modifier.width(5.dp))
                        Txt(s.title, Type.meta(Ink.Sumi, 10.sp), Modifier.weight(1f, fill = false))
                        if (s.time != null) Txt(" ${s.time}", Type.meta(Ink.Ink3, 10.sp))
                    }
                }
            }
            // entries
            val slots = data.slotsOn(date)
            val laneMap = lanes(slots, { it.start }, { it.end })
            slots.forEach { s ->
                val (lane, n) = laneMap[s] ?: (0 to 1)
                val w = (colW - 6.dp) / n
                val past = date < data.today || (date == data.today && s.end <= now)
                Box(
                    Modifier.offset(x + 3.dp + w * lane, y(s.start) + 1.dp).size(w - 2.dp, y(s.end) - y(s.start) - 2.dp),
                ) { WeekBlock(s, past, selected == "${date}-${s.key}") { selected = "${date}-${s.key}" } }
            }
        }
        // the present: across today's column, with the hour in the gutter
        if (todayIdx >= 0) {
            val ny = y(now)
            Canvas(Modifier.offset(gutter + colW * todayIdx, ny).size(colW, 1.dp)) {
                drawLine(Ink.Vermilion, Offset.Zero, Offset(size.width, 0f), 1.5.dp.toPx())
            }
            Canvas(Modifier.offset(gutter + colW * todayIdx - 3.5.dp, ny - 3.dp).size(7.dp)) { drawCircle(Ink.Vermilion) }
            Canvas(Modifier.offset(gutter, ny).size(colW * todayIdx, 1.dp)) {
                drawLine(Ink.Vermilion.copy(alpha = 0.35f), Offset.Zero, Offset(size.width, 0f), 1.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
            }
            Box(Modifier.offset(0.dp, ny - 7.dp).background(Ink.Paper).padding(end = 2.dp)) {
                Txt(data.now.time.hhmm(), Type.metaMedium(Ink.Vermilion, 10.sp))
            }
        }
    }
}

@Composable
private fun WeekBlock(s: Slot, past: Boolean, selected: Boolean, onClick: () -> Unit) {
    val i = interaction(onClick)
    val ink = if (past) s.color.copy(alpha = 0.45f) else s.color
    val fill = when (s.kind) {
        SlotKind.Class -> Ink.wash(s.color, if (past) 0.06f else 0.13f)
        SlotKind.Event -> Ink.Sheet
        else -> Ink.Paper
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().then(i.modifier).background(fill).drawBehind {
            val bw = 2.5.dp.toPx()
            when (s.kind) {
                SlotKind.Study -> {
                    drawLine(ink, Offset(bw / 2, 0f), Offset(bw / 2, size.height), bw,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx())))
                    drawRect(Ink.Rule, Offset(bw, 0f), Size(size.width - bw, size.height), style = Stroke(1.dp.toPx()))
                }
                SlotKind.Exam -> {
                    drawRect(Ink.Sumi, Offset.Zero, size, style = Stroke(1.dp.toPx()))
                    drawRect(Ink.Sumi, Offset.Zero, Size(bw, size.height))
                }
                SlotKind.Event -> drawRect(if (s.color == Ink.Ink3) Ink.Ink3 else ink, Offset.Zero, Size(bw, size.height))
                else -> drawRect(ink, Offset.Zero, Size(bw, size.height))
            }
            if (selected || i.hovered) drawRect(if (selected) Ink.Sumi else Ink.Ink3, Offset.Zero, size, style = Stroke(1.dp.toPx()))
        }.padding(start = 8.dp, end = 4.dp, top = 3.dp),
    ) {
        val titleColor = if (past) Ink.Ink3 else Ink.Sumi
        val metaColor = if (past) Ink.Ink4 else Ink.Ink3
        val lines = if (maxHeight >= 42.dp) 2 else 1
        val time = s.meta.substringBefore("  ·  ")
        val showMeta = maxHeight >= 28.dp
        // a narrow lane (two entries at once) keeps only the essentials
        val narrow = maxWidth < 90.dp
        val veryNarrow = maxWidth < 72.dp
        val title = when {
            !narrow -> s.title
            s.kind == SlotKind.Exam -> s.title
            else -> s.meta.split("  ·  ").last().substringBefore(' ')
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (s.kind == SlotKind.Exam && !narrow) { Mark(MarkKind.Exam, color = Ink.Sumi, size = 8.dp); Spacer(Modifier.width(4.dp)) }
                Txt(title, Type.bodyStrong(titleColor, 11.5.sp).copy(lineHeight = 14.sp), maxLines = lines)
            }
            if (showMeta) {
                val tag = when {
                    narrow -> if (s.kind == SlotKind.Exam) "Exam" else s.tag.lowercase().replaceFirstChar { it.uppercase() }
                    s.kind == SlotKind.Study -> "Study ${s.tag.substringAfter(' ')}"
                    else -> s.meta.split("  ·  ").getOrNull(1) ?: ""
                }
                Txt(if (narrow) (if (veryNarrow) time.substringBefore('–') else "${time.substringBefore('–')}  $tag") else "$time  $tag", Type.meta(metaColor, 9.5.sp).copy(lineHeight = 12.sp))
            }
        }
    }
}
