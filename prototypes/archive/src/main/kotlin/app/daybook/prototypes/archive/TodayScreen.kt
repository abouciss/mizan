package app.daybook.prototypes.archive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.daybook.prototypes.Assignment
import app.daybook.prototypes.EventKind
import app.daybook.prototypes.SampleData
import app.daybook.prototypes.Task
import app.daybook.prototypes.fullName
import app.daybook.prototypes.hhmm
import app.daybook.prototypes.minuteOfDay
import app.daybook.prototypes.relativeTo
import app.daybook.prototypes.shortName
import kotlinx.datetime.LocalDate

/* 01 Today */

fun kindTag(k: EventKind) = when (k) {
    EventKind.Class -> "Class"; EventKind.Lab -> "Lab"; EventKind.Section -> "Discussion"
    EventKind.OfficeHours -> "Office hours"; EventKind.Appointment -> "Appointment"; EventKind.Exam -> "Exam"
}

fun SampleData.slotsOn(date: LocalDate): List<Slot> {
    val ev = eventsOn(date).filter { it.start != null && it.end != null }.map { e ->
        val c = course(e.courseId)
        val kind = when (e.kind) {
            EventKind.Class, EventKind.Lab, EventKind.Section -> SlotKind.Class
            EventKind.Exam -> SlotKind.Exam
            else -> SlotKind.Event
        }
        val title = if (e.kind == EventKind.Class && c != null) c.name else e.title
        Slot(
            e.id, e.start!!.minuteOfDay, e.end!!.minuteOfDay, title,
            listOfNotNull("${e.start!!.hhmm()}–${e.end!!.hhmm()}", e.location, c?.code).joinToString("  ·  "),
            Ink.course(c), kind, kindTag(e.kind).uppercase(),
        )
    }
    val st = planOn(date).map { s ->
        val c = course(s.courseId)
        Slot(
            "study-${s.title}-${s.date}-${s.start}", s.start.minuteOfDay, s.end.minuteOfDay, s.title,
            listOfNotNull("${s.start.hhmm()}–${s.end.hhmm()}", "planned study", c?.code).joinToString("  ·  "),
            Ink.course(c), SlotKind.Study, "STUDY ${s.part}/${s.parts}",
        )
    }
    return ev + st
}

fun SampleData.duesOn(date: LocalDate): List<DueMark> {
    val a = assignments.filter { !it.submitted && it.due.date == date }.map { a ->
        DueMark(
            a.due.time.minuteOfDay, a.due.time.hhmm(), a.title,
            "${course(a.courseId)?.code} · ${duration(a.loggedMinutes)} / ${duration(a.estimateMinutes)}",
            if (a.isExam) MarkKind.Exam else MarkKind.Deadline,
        )
    }
    val t = tasks.filter { !it.done && it.due == date && it.dueTime != null }.map { t ->
        DueMark(
            t.dueTime!!.minuteOfDay, t.dueTime!!.hhmm(), t.title,
            listOfNotNull("Task ${t.ref()}", course(t.courseId)?.code).joinToString(" · "), MarkKind.Open,
        )
    }
    return a + t
}

@Composable
fun TodayScreen(data: SampleData) {
    if (data.isEmpty) { EmptyTodayScreen(data); return }
    var selected by remember { mutableStateOf<String?>(null) }
    ArchivePage(data, Section.Today, index = { TodayIndex(data) }) {
        val c = LocalCompact.current
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                val slots = data.slotsOn(data.today)
                SectionHead("01.1", "Schedule", aside = "${slots.size} entries  ·  08:00–19:00")
                Spacer(Modifier.height(10.dp))
                DayLedger(
                    slots, data.duesOn(data.today), 8, 19, data.now.time.minuteOfDay,
                    Modifier.weight(1f).fillMaxWidth(),
                    marginWidth = if (c) 222.dp else 244.dp,
                    selected = selected, onSelect = { selected = if (selected == it) null else it },
                )
            }
            Spacer(Modifier.width(if (c) 24.dp else 34.dp))
            Column(Modifier.width(if (c) 300.dp else 372.dp).fillMaxHeight()) { TodayAside(data) }
        }
    }
}

@Composable
private fun ColumnScope.TodayIndex(data: SampleData) {
    val compact = LocalCompact.current
    FolioHead(Section.Today)
    Txt(data.today.dayOfWeek.fullName, Type.body(Ink.Ink2, 14.sp))
    Txt("${data.today.day} ${data.today.month.fullName}", Type.title(if (compact) 19.sp else 22.sp))
    Txt("${data.today.year}", Type.body(Ink.Ink3, 13.sp))
    Spacer(Modifier.height(16.dp))
    Label("Term week ${data.termWeek} of ${data.termWeeks}")
    Spacer(Modifier.height(7.dp))
    TermRegister(data.termWeek, data.termWeeks, cell = if (compact) 7.dp else 9.dp, gap = if (compact) 3.dp else 4.dp)
    Spacer(Modifier.height(22.dp))
    Label("The day in brief")
    Spacer(Modifier.height(4.dp))
    if (data.isEmpty) {
        listOf("Classes", "Next", "Study", "Tasks", "Due").forEach {
            Field(it, "—", keyWidth = 62.dp, valueStyle = Type.body(Ink.Ink4, 13.sp))
        }
        return
    }
    val now = data.now.time.minuteOfDay
    val events = data.eventsOn(data.today).filter { it.start != null }
    val classes = events.filter { it.kind in setOf(EventKind.Class, EventKind.Lab, EventKind.Section) }
    val next = events.firstOrNull { it.start!!.minuteOfDay > now }
    val plan = data.planOn(data.today)
    val due = data.openTasks.filter { it.due == data.today }
    val overdue = data.tasks.count { data.overdue(it) }
    val nextDue = data.assignments.filter { !it.submitted && it.due.date == data.today }.minByOrNull { it.due }
    val kw = 62.dp
    Field("Classes", "${classes.size}", keyWidth = kw, note = classes.mapNotNull { data.course(it.courseId)?.code?.substringBefore(' ') }.joinToString(" · "))
    if (next != null) Field(
        "Next", "${next.start!!.hhmm()}  ${data.course(next.courseId)?.code ?: next.title}", keyWidth = kw,
        note = "${next.location} · in ${duration(next.start!!.minuteOfDay - now)}",
    )
    Field("Study", "${plan.size} sessions", keyWidth = kw, note = "${duration(plan.sumOf { it.end.minuteOfDay - it.start.minuteOfDay })} planned")
    Field("Tasks", "${due.size} open", keyWidth = kw, note = if (overdue > 0) "$overdue overdue" else null, noteColor = Ink.Vermilion)
    if (nextDue != null) Field("Due", nextDue.title.substringBefore(':'), keyWidth = kw, note = "${nextDue.due.time.hhmm()} · ${data.course(nextDue.courseId)?.code}")
    if (!compact) {
        Spacer(Modifier.height(24.dp))
        Label("This week")
        Spacer(Modifier.height(6.dp))
        data.weekDays.forEach { d ->
            val isToday = d == data.today
            val n = data.slotsOn(d).size + data.eventsOn(d).count { it.start == null }
            val dues = data.assignments.count { !it.submitted && it.due.date == d } + data.tasks.count { !it.done && it.due == d }
            val past = d < data.today
            Row(
                Modifier.fillMaxWidth().height(21.dp).leftRule(if (isToday) Ink.Vermilion else Ink.Paper).padding(start = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Txt("${d.dayOfWeek.shortName} ${d.day}", if (isToday) Type.metaMedium(Ink.Sumi, 10.5.sp) else Type.meta(if (past) Ink.Ink4 else Ink.Ink2, 10.5.sp), Modifier.width(52.dp))
                Txt("$n entries" + if (dues > 0) "  ·  $dues due" else "", Type.meta(if (past) Ink.Ink4 else Ink.Ink3, 10.5.sp))
            }
        }
    }
}

@Composable
private fun TodayAside(data: SampleData) {
    val compact = LocalCompact.current
    val done = remember { mutableStateMapOf<String, Boolean>() }
    val list = data.tasks.filter { data.overdue(it) || it.due == data.today }
        .sortedWith(compareBy<Task>({ it.done }, { !data.overdue(it) }, { it.dueTime == null }, { it.dueTime }))
    val open = list.count { !it.done }
    val od = list.count { data.overdue(it) }
    SectionHead("01.2", "Due today", aside = "$open open  ·  $od overdue")
    list.forEach { t ->
        val isDone = done[t.id] ?: t.done
        TodayTaskRow(data, t, isDone) { done[t.id] = !isDone }
    }
    Spacer(Modifier.height(if (compact) 18.dp else 24.dp))
    val upcoming = data.assignments.filter { !it.submitted && it.due >= data.now }.sortedBy { it.due }
    SectionHead("01.3", "Forthcoming coursework", aside = "${upcoming.size} open")
    upcoming.take(if (compact) 4 else 5).forEach { DeadlineRow(data, it) }
    Spacer(Modifier.height(if (compact) 18.dp else 24.dp))
    val week = data.courses.map { it to (data.studyOf(it.id).lastOrNull()?.minutes ?: 0) }
    SectionHead("01.4", "Logged this week", aside = duration(week.sumOf { it.second }) + " so far")
    Spacer(Modifier.height(6.dp))
    val max = (week.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    week.forEach { (c, m) ->
        Row(Modifier.fillMaxWidth().height(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Mark(MarkKind.Swatch, color = Ink.course(c), size = 8.dp)
            Spacer(Modifier.width(7.dp))
            Txt(c.code, Type.meta(Ink.Ink2, 10.5.sp), Modifier.width(66.dp))
            Box(Modifier.weight(1f)) {
                Box(Modifier.fillMaxWidth(m / max.toFloat()).height(3.dp).background(Ink.course(c)))
            }
            Txt(duration(m), Type.meta(Ink.Ink2, 10.5.sp), Modifier.width(52.dp).padding(start = 8.dp))
        }
    }
}

@Composable
private fun TodayTaskRow(data: SampleData, t: Task, done: Boolean, onToggle: () -> Unit) {
    val compact = LocalCompact.current
    val i = interaction(onToggle)
    val overdue = !done && data.overdue(t)
    Row(
        Modifier.fillMaxWidth().height(if (compact) 29.dp else 31.dp).then(i.modifier).bottomRule(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Mark(
            when { done -> MarkKind.Done; overdue -> MarkKind.Overdue; else -> MarkKind.Open },
            color = if (done) Ink.Ink4 else if (i.hovered) Ink.Sumi else Ink.Ink2, size = 9.dp,
        )
        Spacer(Modifier.width(10.dp))
        Txt(
            t.title,
            Type.body(if (done) Ink.Ink3 else Ink.Sumi, 13.sp).copy(
                textDecoration = if (done) TextDecoration.LineThrough else if (i.hovered) TextDecoration.Underline else null,
            ),
            Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        val right = when {
            done -> "done"
            overdue -> "overdue · ${t.due!!.shortDate()}"
            t.dueTime != null -> t.dueTime!!.hhmm()
            t.recurring -> "repeats"
            else -> "today"
        }
        val code = data.course(t.courseId)?.code
        if (code != null && !compact) Txt(code, Type.meta(Ink.Ink3, 10.sp), Modifier.padding(end = 10.dp))
        Txt(right, Type.metaMedium(if (overdue) Ink.Vermilion else Ink.Ink2, 10.5.sp))
    }
}

@Composable
private fun DeadlineRow(data: SampleData, a: Assignment) {
    val compact = LocalCompact.current
    val c = data.course(a.courseId)
    val i = interaction {}
    Column(
        Modifier.fillMaxWidth().then(i.modifier).bottomRule().padding(vertical = if (compact) 6.dp else 7.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(a.due.date.relativeTo(data.today), Type.metaMedium(Ink.Sumi, 10.5.sp), Modifier.width(if (compact) 50.dp else 62.dp))
            Mark(if (a.isExam) MarkKind.Exam else MarkKind.Deadline, color = Ink.course(c), size = 8.dp)
            Spacer(Modifier.width(8.dp))
            Txt(
                a.title, Type.body(size = 13.sp).copy(textDecoration = if (i.hovered) TextDecoration.Underline else null),
                Modifier.weight(1f),
            )
            Spacer(Modifier.width(6.dp))
            Txt(a.due.time.hhmm(), Type.meta(Ink.Ink2, 10.5.sp))
        }
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt(if (a.due.date.relativeTo(data.today).length == 3) "${a.due.date.day} ${a.due.date.month.shortName}" else "", Type.meta(Ink.Ink3, 10.sp), Modifier.width(if (compact) 50.dp else 62.dp))
            Txt(data.ref(a), Type.ref(Ink.Ink3, 9.sp), Modifier.width(if (compact) 88.dp else 96.dp))
            ProgressRule(a.loggedMinutes, a.estimateMinutes, Modifier.weight(1f), Ink.course(c))
            Spacer(Modifier.width(8.dp))
            Txt("${duration(a.loggedMinutes)} / ${duration(a.estimateMinutes)}", Type.meta(Ink.Ink3, 10.sp))
        }
    }
}

/* ---- First launch ---- */

@Composable
fun EmptyTodayScreen(data: SampleData) {
    ArchivePage(data, Section.Today, index = { TodayIndex(data) }) {
        val c = LocalCompact.current
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).fillMaxHeight()) {
                SectionHead("01.1", "Schedule", aside = "no entries")
                Spacer(Modifier.height(10.dp))
                DayLedger(
                    emptyList(), emptyList(), 8, 19, data.now.time.minuteOfDay,
                    Modifier.weight(1f).fillMaxWidth(), marginWidth = if (c) 222.dp else 244.dp,
                )
            }
            Spacer(Modifier.width(if (c) 24.dp else 34.dp))
            Column(Modifier.width(if (c) 300.dp else 372.dp).fillMaxHeight()) { BlankCard(data) }
        }
    }
}

@Composable
private fun BlankCard(data: SampleData) {
    val compact = LocalCompact.current
    SectionHead("01.2", "First entry", aside = "catalogue card, unfilled")
    Spacer(Modifier.height(14.dp))
    Column(
        Modifier.fillMaxWidth().background(Ink.Sheet).padding(horizontal = 18.dp, vertical = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("COURSE", Type.label(Ink.Ink2))
            Spacer(Modifier.weight(1f))
            Txt("${data.termName}  ·  card 001", Type.ref(Ink.Ink3, 9.sp))
        }
        Spacer(Modifier.height(10.dp))
        HRule(Ink.RuleStrong)
        listOf("Code", "Title", "Instructor", "Meets", "Room").forEach { k ->
            Row(Modifier.fillMaxWidth().height(if (compact) 32.dp else 36.dp).bottomRule(Ink.Ink4), verticalAlignment = Alignment.Bottom) {
                Txt(k.uppercase(), Type.label(Ink.Ink3), Modifier.padding(bottom = 5.dp))
            }
        }
        Spacer(Modifier.height(16.dp))
        Txt(
            "Enter your first course; its classes will be ruled into this page.",
            Type.body(Ink.Ink2, 13.sp), maxLines = 3,
        )
        Spacer(Modifier.height(14.dp))
        Row {
            TextAction("Enter a course", active = true, style = Type.bodyStrong(Ink.Sumi, 13.sp))
            Spacer(Modifier.width(22.dp))
            TextAction("Add a task instead", style = Type.body(Ink.Ink2, 13.sp))
        }
    }
    Spacer(Modifier.height(if (compact) 20.dp else 28.dp))
    SectionHead("01.3", "Due today", aside = "nothing recorded")
    repeat(if (compact) 3 else 4) { n ->
        Row(Modifier.fillMaxWidth().height(31.dp).bottomRule(), verticalAlignment = Alignment.CenterVertically) {
            Mark(MarkKind.Open, color = Ink.Ink4, size = 9.dp)
            Spacer(Modifier.width(10.dp))
            Txt("T.${(n + 1).toString().padStart(2, '0')}", Type.ref(Ink.Ink4, 9.sp))
        }
    }
}
