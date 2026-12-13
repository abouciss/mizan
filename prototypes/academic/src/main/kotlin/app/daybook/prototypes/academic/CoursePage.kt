package app.daybook.prototypes.academic

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Assignment
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.fullName
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDateTime

private fun kindName(k: EventKind) = when (k) {
    EventKind.Class -> "Lecture"
    EventKind.Lab -> "Lab"
    EventKind.Section -> "Discussion"
    EventKind.OfficeHours -> "Office hours"
    EventKind.Appointment -> "Appointment"
    EventKind.Exam -> "Examination"
}

@Composable
fun CoursePage(data: SampleData, courseId: String, onCourse: (String) -> Unit) {
    val compact = LocalCompact.current
    val c = data.course(courseId) ?: return
    val cloth = Ac.cloth(c.colorIndex)
    val index = data.courses.indexOf(c) + 1
    val meetings = data.meetingsOf(c.id)
    // Next meeting: the first class event of this course after now, within the displayed week.
    val next = data.events.filter { it.courseId == c.id && it.start != null && LocalDateTime(it.date, it.start!!) > data.now && it.kind != EventKind.OfficeHours && it.kind != EventKind.Appointment }
        .minByOrNull { LocalDateTime(it.date, it.start!!) }

    Column(Modifier.fillMaxSize()) {
        // Chapter opening
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.width(if (compact) 8.dp else 10.dp).height(if (compact) 118.dp else 138.dp).background(cloth))
            HSpace(if (compact) 20.dp else 26.dp)
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Txt("Chapter ${roman(index)}", T.meta(compact).c(Ac.Ink3))
                    HSpace(12.dp)
                    Txt(c.code, T.figure(compact).c(Ac.Ink2))
                }
                VSpace(2.dp)
                Txt(c.name, T.display(compact), maxLines = 1)
                VSpace(if (compact) 6.dp else 8.dp)
                val kinds = meetings.groupBy { it.kind }.map { (k, ms) ->
                    "${kindName(k).lowercase()}${if (k == EventKind.Class) "s" else ""} on ${joinProse(ms.flatMap { it.days }.distinct().map { it.fullName + "s" })}"
                }
                Txt("${c.instructor}. ${kinds.joinToString("; ").replaceFirstChar { it.uppercase() }}.", T.lede(compact), maxLines = 2)
            }
            HSpace(if (compact) 28.dp else 48.dp)
            if (next != null) {
                Column(Modifier.width(if (compact) 200.dp else 240.dp).padding(top = 4.dp)) {
                    Txt("Next meeting", T.meta(compact).c(Ac.Ink3))
                    VSpace(2.dp)
                    val dayWord = if (next.date == data.today) "Today" else next.date.dayOfWeek.fullName
                    Txt("$dayWord, ${next.start!!.hhmm()}", T.section(compact).copy(fontStyle = FontStyle.Normal, fontSize = if (compact) 23.sp else 26.sp, lineHeight = 30.sp).tnum())
                    Txt("${kindName(next.kind)}, ${next.location}", T.meta(compact).c(Ac.Ink))
                    if (next.date == data.today) {
                        val mins = minutesBetween(data.now.time, next.start!!)
                        Txt("begins in $mins minutes", T.meta(compact).c(Ac.Burgundy))
                    }
                }
            }
        }
        VSpace(if (compact) 14.dp else 20.dp)
        // The chapter's contents
        val sections = listOf("Coursework", "Record of study", "Meetings", "Open tasks", "Other courses")
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Txt("In this chapter", T.meta(compact).c(Ac.Ink3), Modifier.padding(bottom = 2.dp))
            sections.forEachIndexed { i, s ->
                HSpace(if (compact) 16.dp else 22.dp)
                Txt("${i + 1}", T.small(compact).c(Ac.GreenText), Modifier.padding(bottom = 3.dp))
                HSpace(5.dp)
                TextAction(s, style = T.body(compact).c(Ac.Ink2).copy(fontSize = if (compact) 15.sp else 16.sp))
            }
        }
        VSpace(if (compact) 16.dp else 26.dp)
        Row(Modifier.fillMaxWidth().weight(1f)) {
            Column(Modifier.weight(0.58f).fillMaxHeight()) {
                SectionHead(1, "Coursework", aside = {
                    val list = data.assignmentsOf(c.id)
                    Txt("${word(list.count { it.submitted })} of ${word(list.size)} submitted", T.meta(compact))
                })
                data.assignmentsOf(c.id).forEach { a -> CourseworkRow(data, a, cloth) }
                VSpace(if (compact) 18.dp else 30.dp)
                StudyRecord(data, c.id, cloth, Modifier.fillMaxWidth().weight(1f))
            }
            HSpace(if (compact) 32.dp else 52.dp)
            Column(Modifier.weight(0.42f).fillMaxHeight()) {
                SectionHead(3, "Meetings")
                meetings.forEach { m ->
                    Row(Modifier.fillMaxWidth().height(if (compact) 27.dp else 30.dp), verticalAlignment = Alignment.CenterVertically) {
                        Txt(m.days.joinToString(", ") { it.shortName }, T.body(compact), Modifier.width(if (compact) 78.dp else 92.dp))
                        Txt(span(m.start, m.end), T.figure(compact).c(Ac.Ink), Modifier.width(if (compact) 100.dp else 110.dp))
                        Txt("${kindName(m.kind)}, ${m.location}", T.meta(compact), Modifier.weight(1f))
                    }
                    HRule()
                }
                if (!compact) {
                    val plan = data.plan.filter { it.courseId == c.id }.sortedWith(compareBy({ it.date }, { it.start }))
                    if (plan.isNotEmpty()) {
                        VSpace(10.dp)
                        Txt("Study planned this week", T.meta(compact).c(Ac.Ink3))
                        plan.forEach { s ->
                            Row(Modifier.fillMaxWidth().height(26.dp), verticalAlignment = Alignment.CenterVertically) {
                                Txt(s.date.dayOfWeek.shortName, T.body(compact).italic(), Modifier.width(92.dp))
                                Txt(span(s.start, s.end), T.figure(compact), Modifier.width(110.dp))
                                Txt("${s.title.substringBefore(":")}, ${s.part} of ${s.parts}", T.meta(compact), Modifier.weight(1f))
                            }
                        }
                    }
                }
                VSpace(if (compact) 16.dp else 24.dp)
                val tasks = data.tasksOf(c.id).filter { !it.done }
                val notes = data.tasks.filter { it.notes != null }.mapIndexed { i, t -> t.id to i + 1 }.toMap()
                SectionHead(4, "Open tasks", aside = { Txt(word(tasks.size), T.meta(compact)) })
                tasks.sortedBy { it.due }.forEach { t ->
                    Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 4.dp else 6.dp)) {
                        TickBox(false, data.overdue(t), Modifier.padding(top = 5.dp))
                        HSpace(12.dp)
                        Column(Modifier.weight(1f)) {
                            Txt(withNote(t.title, notes[t.id]), T.body(compact))
                            val due = t.due?.let { "due ${it.dayOfWeek.fullName}" }
                            Txt(listOfNotNull(due, taskMeta(data, t).split(", ").drop(1).joinToString(", ").ifEmpty { null }).joinToString(", "),
                                T.meta(compact).copy(fontSize = if (compact) 13.5.sp else 14.5.sp))
                        }
                    }
                }
                tasks.filter { it.id in notes }.forEach { t ->
                    Row(Modifier.padding(top = 4.dp)) {
                        Txt("${notes[t.id]}", T.small(compact).c(Ac.GreenText), Modifier.width(25.dp))
                        Txt(t.notes!!, T.meta(compact).copy(fontSize = if (compact) 13.5.sp else 14.5.sp), Modifier.weight(1f), maxLines = 2)
                    }
                }
                VSpace(if (compact) 16.dp else 24.dp)
                SectionHead(5, "Other courses")
                data.courses.filter { it.id != c.id }.forEach { o ->
                    val (src, hovered) = rememberHover()
                    val nextDue = data.assignmentsOf(o.id).firstOrNull { !it.submitted && it.due >= data.now }
                    Row(Modifier.fillMaxWidth().height(if (compact) 30.dp else 34.dp).press(src) { onCourse(o.id) }, verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp, 14.dp).background(Ac.cloth(o.colorIndex)))
                        HSpace(10.dp)
                        Txt(o.code, T.figure(compact).c(Ac.Ink2), Modifier.width(if (compact) 84.dp else 92.dp))
                        Txt(o.name, T.body(compact).copy(fontStyle = if (hovered) FontStyle.Italic else FontStyle.Normal), Modifier.weight(1f))
                        if (nextDue != null && !compact) {
                            Txt("next \u2020 ${nextDue.due.date.mediumName()}", T.meta(compact).tnum().copy(textAlign = TextAlign.End), Modifier.width(140.dp))
                        }
                    }
                    HRule(if (hovered) Ac.Ink2 else Ac.Rule)
                }
            }
        }
    }
}

@Composable
private fun CourseworkRow(data: SampleData, a: Assignment, cloth: androidx.compose.ui.graphics.Color) {
    val compact = LocalCompact.current
    val (src, hovered) = rememberHover()
    val days = (a.due.date.toEpochDays() - data.today.toEpochDays()).toInt()
    val status = when {
        a.submitted -> "submitted"
        days == 0 -> "due today"
        days == 1 -> "due tomorrow"
        days > 0 -> "due in ${word(days)} days"
        else -> "overdue"
    }
    Column(Modifier.fillMaxWidth().press(src) {}) {
        Row(Modifier.fillMaxWidth().padding(vertical = if (compact) 7.dp else 10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.width(if (compact) 88.dp else 100.dp)) {
                Txt(a.due.date.mediumName(), T.figure(compact).c(Ac.Ink))
                Txt(a.due.time.hhmm(), T.small(compact))
            }
            Txt(if (a.isExam) "‡" else "†", T.body(compact).c(Ac.GreenText), Modifier.width(18.dp))
            Column(Modifier.weight(1f)) {
                Txt(a.title, T.body(compact).copy(fontStyle = if (hovered) FontStyle.Italic else FontStyle.Normal))
                Txt((if (a.isExam) "Examination, " else "") + status, T.meta(compact).c(if (a.submitted) Ac.GreenText else Ac.Ink2))
            }
            HSpace(16.dp)
            Column(Modifier.width(if (compact) 128.dp else 190.dp).padding(top = 6.dp)) {
                Measure(a.loggedMinutes / a.estimateMinutes.toFloat(), if (a.submitted) cloth.copy(alpha = 0.55f) else cloth, Modifier.fillMaxWidth(), over = a.loggedMinutes > a.estimateMinutes)
                VSpace(3.dp)
                Txt("${dur(a.loggedMinutes)} of ${dur(a.estimateMinutes)}", T.small(compact).c(Ac.Ink2).copy(textAlign = TextAlign.End), Modifier.fillMaxWidth())
            }
        }
        HRule(if (hovered) Ac.Ink2 else Ac.Rule)
    }
}

/** Eight weeks of logged study, set as a numbered figure with a caption; the current week is still open. */
@Composable
private fun StudyRecord(data: SampleData, courseId: String, cloth: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    val compact = LocalCompact.current
    val code = data.course(courseId)?.code ?: ""
    val weeks = data.studyOf(courseId)
    val total = weeks.sumOf { it.minutes }
    val done = weeks.dropLast(1)
    val mean = if (done.isNotEmpty()) done.sumOf { it.minutes } / done.size else 0
    val max = (weeks.maxOfOrNull { it.minutes } ?: 1).coerceAtLeast(60)
    val labelH = 21.dp
    Column(modifier) {
        SectionHead(2, "Record of study", aside = { Txt("${dur(total)} over ${word(weeks.size)} weeks", T.meta(compact)) })
        VSpace(if (compact) 8.dp else 14.dp)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(0.dp)) {
                weeks.forEachIndexed { i, w ->
                    val current = i == weeks.lastIndex
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Bottom, horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.height(labelH), contentAlignment = Alignment.TopCenter) {
                            Txt(dur(w.minutes), T.small(compact).c(if (current) Ac.Ink2 else Ac.Ink).copy(fontStyle = if (current) FontStyle.Italic else FontStyle.Normal))
                        }
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                            val h = maxHeight * (w.minutes / max.toFloat())
                            Box(Modifier.align(Alignment.BottomCenter).width(if (compact) 18.dp else 22.dp).height(h)
                                .background(if (current) cloth.copy(alpha = 0.32f) else cloth))
                        }
                    }
                }
            }
            // The mean of the completed weeks, as a broken rule across the figure.
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(top = labelH)) {
                val y = maxHeight * (1f - mean / max.toFloat())
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                    val yy = y.toPx()
                    drawLine(Ac.Ink2, androidx.compose.ui.geometry.Offset(0f, yy), androidx.compose.ui.geometry.Offset(size.width, yy), 1f,
                        pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(4f, 4f)))
                }
            }
        }
        HRule(Ac.RuleStrong)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            weeks.forEachIndexed { i, w ->
                val current = i == weeks.lastIndex
                val termWeek = data.termWeek - (weeks.lastIndex - i)
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Txt("week $termWeek", T.small(compact).c(if (current) Ac.Burgundy else Ac.Ink2).copy(fontWeight = if (current) FontWeight.Medium else FontWeight.Normal))
                    Txt(w.weekStart.dayMonth(), T.small(compact).copy(fontSize = 12.5.sp))
                }
            }
        }
        VSpace(if (compact) 8.dp else 12.dp)
        val first = data.termWeek - weeks.lastIndex
        Txt("Figure 1. Study logged for $code in weeks $first to ${data.termWeek}. The broken rule marks the mean of the seven completed weeks, ${dur(mean)}; week ${data.termWeek} is still in progress.",
            T.meta(compact).copy(fontSize = if (compact) 13.5.sp else 14.5.sp, lineHeight = if (compact) 17.sp else 19.sp), maxLines = 2)
    }
}
