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
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Course
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.minuteOfDay
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate

/* 04 Courses: one course's record. */

@Composable
fun CourseScreen(data: SampleData, courseId: String) {
    var current by remember { mutableStateOf(courseId) }
    val course = data.course(current) ?: data.courses.first()
    ArchivePage(data, Section.Courses, index = { CourseIndex(data, course.id) { current = it } }) {
        val compact = LocalCompact.current
        Column(Modifier.fillMaxSize()) {
            CourseHeader(data, course)
            Spacer(Modifier.height(if (compact) 16.dp else 22.dp))
            Row(Modifier.weight(1f).fillMaxWidth()) {
                Column(Modifier.weight(1.25f).fillMaxHeight()) {
                    Coursework(data, course)
                    Spacer(Modifier.height(if (compact) 16.dp else 24.dp))
                    TermLine(data, course)
                    Spacer(Modifier.height(if (compact) 16.dp else 24.dp))
                    CourseTasks(data, course)
                    if (!compact) {
                        Spacer(Modifier.height(24.dp))
                        PlannedThisWeek(data, course)
                    }
                }
                Spacer(Modifier.width(if (compact) 26.dp else 36.dp))
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    Meetings(data, course)
                    Spacer(Modifier.height(if (compact) 16.dp else 24.dp))
                    StudyChart(data, course)
                    if (compact) {
                        Spacer(Modifier.height(16.dp))
                        PlannedThisWeek(data, course)
                    } else {
                        Spacer(Modifier.height(24.dp))
                        RemainingWork(data, course)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.CourseIndex(data: SampleData, active: String, onPick: (String) -> Unit) {
    val compact = LocalCompact.current
    FolioHead(Section.Courses, "${data.courses.size} courses  ·  ${data.termName}")
    Label("Catalogue")
    Spacer(Modifier.height(6.dp))
    data.courses.forEachIndexed { n, c ->
        val on = c.id == active
        val i = interaction { onPick(c.id) }
        val logged = data.studyOf(c.id).sumOf { it.minutes }
        Column(
            Modifier.fillMaxWidth().then(i.modifier).bottomRule().drawBehind {
                if (on) drawRect(Ink.Vermilion, Offset(0f, 6.dp.toPx()), Size(2.dp.toPx(), size.height - 12.dp.toPx()))
            }.padding(start = 12.dp, top = if (compact) 7.dp else 9.dp, bottom = if (compact) 7.dp else 9.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Txt("04.${n + 1}", Type.ref(if (on) Ink.Vermilion else Ink.Ink3, 9.sp), Modifier.width(36.dp))
                Mark(MarkKind.Swatch, color = Ink.course(c), size = 8.dp)
                Spacer(Modifier.width(6.dp))
                Txt(c.code, Type.metaMedium(if (on) Ink.Sumi else Ink.Ink2, 10.5.sp))
            }
            Txt(
                c.name,
                (if (on) Type.bodyStrong(size = 13.sp) else Type.body(if (i.hovered) Ink.Sumi else Ink.Ink2, 13.sp))
                    .copy(textDecoration = if (i.hovered && !on) TextDecoration.Underline else null),
                Modifier.padding(start = 36.dp, top = 1.dp), maxLines = 2,
            )
            Txt("${duration(logged)} logged this term", Type.meta(Ink.Ink3, 10.sp), Modifier.padding(start = 36.dp))
        }
    }
    Spacer(Modifier.height(16.dp))
    TextAction("Enter a course", style = Type.body(Ink.Ink2, 12.5.sp), modifier = Modifier.padding(start = 12.dp))
}

@Composable
private fun CourseHeader(data: SampleData, c: Course) {
    val compact = LocalCompact.current
    val now = data.now
    val next = data.events.filter { it.courseId == c.id && it.start != null && kotlinx.datetime.LocalDateTime(it.date, it.start!!) > now }
        .minByOrNull { kotlinx.datetime.LocalDateTime(it.date, it.start!!) }
    Row(Modifier.fillMaxWidth().bottomRule(Ink.RuleStrong).padding(bottom = 14.dp), verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Mark(MarkKind.Swatch, color = Ink.course(c), size = 11.dp)
                Spacer(Modifier.width(8.dp))
                Txt(c.code, Type.label(Ink.Sumi, 11.sp))
                Spacer(Modifier.width(10.dp))
                Txt("${data.termName}  ·  ${data.meetingsOf(c.id).sumOf { it.days.size }} meetings a week", Type.meta(Ink.Ink3, 10.5.sp))
            }
            Spacer(Modifier.height(4.dp))
            Txt(c.name, Type.title(if (compact) 28.sp else 34.sp))
            Txt(c.instructor, Type.body(Ink.Ink2, 14.sp))
        }
        if (next != null) Column(Modifier.width(if (compact) 230.dp else 270.dp).padding(bottom = 2.dp)) {
            Label("Next meeting")
            Spacer(Modifier.height(4.dp))
            Txt("${next.date.relativeLabel(data.today)}  ${next.start!!.hhmm()}–${next.end!!.hhmm()}", Type.bodyStrong(size = 15.sp))
            val mins = if (next.date == data.today) next.start!!.minuteOfDay - now.time.minuteOfDay else null
            Txt(
                buildAnnotatedString {
                    append("${kindTag(next.kind)}  ·  ${next.location}")
                    if (mins != null) withStyle(Type.metaMedium(Ink.Vermilion, 11.sp).toSpanStyle()) { append("  ·  in ${duration(mins)}") }
                },
                Type.meta(Ink.Ink2, 11.sp),
            )
        }
    }
}

private fun LocalDate.relativeLabel(today: LocalDate): String {
    val d = toEpochDays() - today.toEpochDays()
    return when (d) { 0L -> "Today"; 1L -> "Tomorrow"; else -> shortDate() }
}

@Composable
private fun Coursework(data: SampleData, c: Course) {
    val compact = LocalCompact.current
    val items = data.assignmentsOf(c.id)
    SectionHead("04.1", "Coursework", aside = "${items.size} items  ·  ${items.count { it.submitted }} submitted")
    items.forEach { a ->
        val i = interaction {}
        Column(Modifier.fillMaxWidth().then(i.modifier).bottomRule().padding(vertical = if (compact) 6.dp else 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(20.dp)) {
                    Mark(
                        when { a.submitted -> MarkKind.Submitted; a.isExam -> MarkKind.Exam; else -> MarkKind.Deadline },
                        color = if (a.submitted) Ink.Ink3 else Ink.course(c), size = 9.dp,
                    )
                }
                Txt(data.ref(a), Type.ref(Ink.Ink3, 9.5.sp), Modifier.width(92.dp))
                Txt(
                    a.title,
                    Type.body(if (a.submitted) Ink.Ink2 else Ink.Sumi, 13.5.sp).copy(textDecoration = if (i.hovered) TextDecoration.Underline else null),
                    Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                Txt("${a.due.date.shortDate()}  ·  ${a.due.time.hhmm()}", Type.meta(Ink.Ink2, 10.5.sp))
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.width(20.dp))
                val days = a.due.date.toEpochDays() - data.today.toEpochDays()
                val status = when {
                    a.submitted -> "Submitted"
                    a.isExam -> "Examination · ${daysFrom(days).lowercase()}"
                    else -> "Open · due ${daysFrom(days).lowercase()}"
                }
                Txt(status, Type.meta(if (a.submitted) Ink.Ink3 else Ink.Ink2, 10.5.sp), Modifier.width(92.dp + 80.dp))
                ProgressRule(a.loggedMinutes, a.estimateMinutes, Modifier.weight(1f), if (a.submitted) Ink.Ink3 else Ink.course(c))
                Spacer(Modifier.width(10.dp))
                val pct = if (a.estimateMinutes > 0) a.loggedMinutes * 100 / a.estimateMinutes else 0
                Txt(
                    "${duration(a.loggedMinutes)} of ${duration(a.estimateMinutes)}  ·  $pct%",
                    Type.meta(Ink.Ink3, 10.5.sp), Modifier.width(if (compact) 118.dp else 130.dp), align = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
        }
    }
}

/** The term as a ruled line of weeks, with this course's coursework placed on it. */
@Composable
private fun TermLine(data: SampleData, c: Course) {
    val items = data.assignmentsOf(c.id)
    SectionHead("04.2", "Across the term", aside = "weeks 1–${data.termWeeks}  ·  coursework by due week")
    Spacer(Modifier.height(10.dp))
    fun termWeekOf(d: LocalDate): Int = data.termWeek + Math.floorDiv((d.toEpochDays() - data.weekStart.toEpochDays()).toInt(), 7)
    BoxWithConstraints(Modifier.fillMaxWidth().height(58.dp)) {
        val n = data.termWeeks
        val cw = maxWidth / n
        Canvas(Modifier.fillMaxSize()) {
            val y = 22.dp.toPx()
            drawLine(Ink.Ink3, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            for (w in 0..n) {
                val x = (cw * w).toPx().coerceAtMost(size.width - 1)
                drawLine(Ink.Ink3, Offset(x, y - 4.dp.toPx()), Offset(x, y + 4.dp.toPx()), 1.dp.toPx())
            }
            // elapsed weeks: a heavier rule up to now
            val dayFrac = data.today.dayOfWeek.ordinal / 7f + (data.now.time.minuteOfDay / 1440f) / 7f
            val nx = (cw * (data.termWeek - 1 + dayFrac)).toPx()
            drawLine(Ink.Ink2, Offset(0f, y), Offset(nx, y), 2.dp.toPx())
            drawLine(Ink.Vermilion, Offset(nx, y - 9.dp.toPx()), Offset(nx, y + 9.dp.toPx()), 1.5.dp.toPx())
        }
        for (w in 1..n) {
            Txt(
                "$w", Type.meta(if (w == data.termWeek) Ink.Vermilion else Ink.Ink3, 9.5.sp),
                Modifier.offset(cw * (w - 1), 32.dp).width(cw), align = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        // items: marks above the line, at their day within the week
        items.groupBy { termWeekOf(it.due.date) }.forEach { (w, list) ->
            list.forEachIndexed { k, a ->
                val frac = a.due.date.dayOfWeek.ordinal / 7f
                Box(Modifier.offset(cw * (w - 1 + frac) - 4.5.dp + 11.dp * k, 4.dp)) {
                    Mark(
                        when { a.submitted -> MarkKind.Submitted; a.isExam -> MarkKind.Exam; else -> MarkKind.Deadline },
                        color = if (a.submitted) Ink.Ink3 else Ink.course(c), size = 9.dp,
                    )
                }
            }
        }
        Txt("today", Type.meta(Ink.Vermilion, 9.5.sp), Modifier.offset(cw * (data.termWeek - 1) + 4.dp, 46.dp))
    }
}

@Composable
private fun CourseTasks(data: SampleData, c: Course) {
    val compact = LocalCompact.current
    val tasks = data.tasksOf(c.id).sortedWith(compareBy({ it.done }, { it.due }))
    SectionHead("04.3", "Tasks", aside = "${tasks.count { !it.done }} open")
    tasks.forEach { t ->
        val i = interaction {}
        val overdue = data.overdue(t)
        Row(Modifier.fillMaxWidth().height(if (compact) 28.dp else 30.dp).then(i.modifier).bottomRule(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(20.dp)) {
                Mark(when { t.done -> MarkKind.Done; overdue -> MarkKind.Overdue; else -> MarkKind.Open }, color = if (t.done) Ink.Ink4 else Ink.Ink2)
            }
            Txt(t.ref(), Type.ref(Ink.Ink3, 9.5.sp), Modifier.width(46.dp))
            Txt(
                t.title, Type.body(if (t.done) Ink.Ink3 else Ink.Sumi, 13.sp).copy(
                    textDecoration = if (t.done) TextDecoration.LineThrough else if (i.hovered) TextDecoration.Underline else null,
                ), Modifier.weight(1f),
            )
            if (t.subtasksTotal > 0) Txt("${t.subtasksDone}/${t.subtasksTotal} parts", Type.meta(Ink.Ink3, 10.sp), Modifier.padding(horizontal = 8.dp))
            Txt(t.due?.shortDate() ?: "—", Type.meta(if (overdue) Ink.Vermilion else Ink.Ink2, 10.5.sp), Modifier.width(78.dp))
            Txt(t.estimateMinutes?.let { duration(it) } ?: "—", Type.meta(Ink.Ink2, 10.5.sp), Modifier.width(48.dp))
            PriorityTicks(t.priority)
        }
    }
    if (tasks.isEmpty()) Txt("No tasks filed under this course.", Type.meta(Ink.Ink3, 11.sp), Modifier.padding(top = 8.dp))
}

@Composable
private fun Meetings(data: SampleData, c: Course) {
    val ms = data.meetingsOf(c.id)
    SectionHead("04.4", "Weekly meetings")
    ms.forEach { m ->
        Row(Modifier.fillMaxWidth().height(30.dp).bottomRule(), verticalAlignment = Alignment.CenterVertically) {
            Txt(m.days.joinToString(" · ") { it.shortName }, Type.metaMedium(Ink.Sumi, 11.sp), Modifier.width(112.dp))
            Txt("${m.start.hhmm()}–${m.end.hhmm()}", Type.meta(Ink.Ink2, 11.sp), Modifier.width(84.dp))
            Txt(if (m.kind == EventKind.Section) "Discussion" else kindTag(m.kind), Type.body(size = 12.5.sp), Modifier.weight(1f))
            Txt(m.location, Type.meta(Ink.Ink3, 10.5.sp))
        }
    }
}

@Composable
private fun StudyChart(data: SampleData, c: Course) {
    val compact = LocalCompact.current
    val weeks = data.studyOf(c.id)
    val total = weeks.sumOf { it.minutes }
    val done = weeks.dropLast(1)
    val avg = if (done.isEmpty()) 0 else done.sumOf { it.minutes } / done.size
    SectionHead("04.5", "Study logged, eight weeks", aside = "${duration(total)} in all")
    Spacer(Modifier.height(10.dp))
    val color = Ink.course(c)
    val max = ((weeks.maxOfOrNull { it.minutes } ?: 60).coerceAtLeast(60) + 30)
    BoxWithConstraints(Modifier.fillMaxWidth().height(if (compact) 128.dp else 230.dp)) {
        val labelH = 18.dp
        val chartH = maxHeight - labelH
        val n = weeks.size.coerceAtLeast(1)
        val cw = maxWidth / n
        Canvas(Modifier.fillMaxSize()) {
            val base = chartH.toPx()
            drawLine(Ink.RuleStrong, Offset(0f, base), Offset(size.width, base), 1.dp.toPx())
            weeks.forEachIndexed { i, w ->
                val h = base * w.minutes / max
                val bw = (cw * 0.2f).toPx()
                val x = (cw * i).toPx() + ((cw.toPx() - bw) / 2)
                val last = i == weeks.lastIndex
                if (last) drawRect(color, Offset(x, base - h), Size(bw, h), style = Stroke(1.dp.toPx()))
                else drawRect(color, Offset(x, base - h), Size(bw, h))
            }
            val ay = base - base * avg / max
            drawLine(Ink.Ink3, Offset(0f, ay), Offset(size.width, ay), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
        }
        weeks.forEachIndexed { i, w ->
            val h = chartH * (w.minutes.toFloat() / max)
            Txt(
                "${w.minutes / 60}:${(w.minutes % 60).toString().padStart(2, '0')}", Type.meta(Ink.Ink2, 9.5.sp),
                Modifier.offset(cw * i + cw / 2 - 16.dp, chartH - h - 15.dp).width(32.dp).background(Ink.Paper),
                align = androidx.compose.ui.text.style.TextAlign.Center,
            )
            val tw = data.termWeek - (weeks.lastIndex - i)
            Txt(
                if (i == weeks.lastIndex) "wk $tw, so far" else "wk $tw",
                Type.meta(if (i == weeks.lastIndex) Ink.Vermilion else Ink.Ink3, 9.5.sp),
                Modifier.offset(cw * i - 10.dp, chartH + 4.dp).width(cw + 20.dp), align = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(14.dp).height(1.dp).drawBehind {
            drawLine(Ink.Ink3, Offset(0f, 0f), Offset(size.width, 0f), 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())))
        })
        Spacer(Modifier.width(6.dp))
        Txt("average of the seven complete weeks, ${duration(avg)}", Type.meta(Ink.Ink3, 10.sp))
    }
}

/** What the open coursework still asks for, from its estimates and the time logged against them. */
@Composable
private fun RemainingWork(data: SampleData, c: Course) {
    val open = data.assignmentsOf(c.id).filter { !it.submitted }
    val est = open.sumOf { it.estimateMinutes }
    val logged = open.sumOf { it.loggedMinutes }
    val planned = data.plan.filter { it.courseId == c.id && (it.date > data.today || (it.date == data.today && it.start.minuteOfDay >= data.now.time.minuteOfDay)) }
        .sumOf { it.end.minuteOfDay - it.start.minuteOfDay }
    val last = open.maxByOrNull { it.due }
    SectionHead("04.7", "Open coursework, by the hours", aside = "${open.size} items")
    val kw = 150.dp
    val vs = Type.body(size = 13.sp)
    Field("Estimated", duration(est), keyWidth = kw, valueStyle = vs)
    Field("Logged against it", duration(logged), keyWidth = kw, valueStyle = vs)
    Field("Remaining", duration((est - logged).coerceAtLeast(0)), keyWidth = kw, valueStyle = Type.bodyStrong(size = 13.sp),
        note = last?.let { "until ${it.due.date.shortDate()}, ${it.title.lowercase()}" })
    Field("Planned, rest of week", duration(planned), keyWidth = kw, valueStyle = vs)
}

@Composable
private fun PlannedThisWeek(data: SampleData, c: Course) {
    val plan = data.plan.filter { it.courseId == c.id }.sortedWith(compareBy({ it.date }, { it.start }))
    val mins = plan.sumOf { it.end.minuteOfDay - it.start.minuteOfDay }
    SectionHead("04.6", "Planned study this week", aside = "${plan.size} sessions  ·  ${duration(mins)}")
    plan.forEach { s ->
        val past = s.date < data.today || (s.date == data.today && s.end.minuteOfDay <= data.now.time.minuteOfDay)
        Row(Modifier.fillMaxWidth().height(26.dp).bottomRule(), verticalAlignment = Alignment.CenterVertically) {
            Mark(MarkKind.Study, color = Ink.course(c), size = 12.dp)
            Spacer(Modifier.width(8.dp))
            Txt(s.date.relativeLabel(data.today), Type.metaMedium(if (past) Ink.Ink3 else Ink.Sumi, 10.5.sp), Modifier.width(78.dp))
            Txt("${s.start.hhmm()}–${s.end.hhmm()}", Type.meta(Ink.Ink2, 10.5.sp), Modifier.width(78.dp))
            Txt(s.title, Type.body(if (past) Ink.Ink3 else Ink.Sumi, 12.sp), Modifier.weight(1f))
            Txt("${s.part}/${s.parts}", Type.meta(Ink.Ink3, 10.sp), Modifier.padding(start = 6.dp))
        }
    }
    if (plan.isEmpty()) Txt("Nothing planned for this course this week.", Type.meta(Ink.Ink3, 11.sp), Modifier.padding(top = 8.dp))
}
