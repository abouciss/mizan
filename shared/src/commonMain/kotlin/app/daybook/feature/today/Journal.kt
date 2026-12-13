package app.daybook.feature.today

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.Button
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanMark
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Stroke
import app.daybook.designsystem.Text
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.isoWeekNumber
import app.daybook.domain.model.Course
import app.daybook.domain.minutesOfDay
import app.daybook.feature.tasks.AddTaskRow
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.format.MonthNames

/**
 * Today on a phone, set as a page of a journal rather than a dashboard. Read from the top:
 *
 * 1. the mark, and Settings, in the margin above the page;
 * 2. the day, large, then its date and week;
 * 3. the greeting and what is left of the day, as a note;
 * 4. a line to write a task on;
 * 5. the day's schedule, in time order, with the present marked where it falls;
 * 6. what is overdue, what is due, and the week ahead: the same rows as everywhere,
 *    completed, edited and re-prioritised the same way.
 *
 * Everything is one scroll; sections are divided by rules, not boxes.
 */
@Composable
internal fun Journal(
    state: TodayUiState,
    courses: List<Course>,
    viewModel: TodayViewModel,
    listFocus: FocusRequester,
    onOpenTasks: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val all = state.rows.valueOrNull.orEmpty()
    // Today's events are on the journal's own schedule; the week ahead stays in the list.
    val rows = all.filterNot { (it is TodayRow.Event && !it.upcoming) || (it is TodayRow.Header && it.title == "Schedule") }
    TodayList(
        rows,
        state,
        viewModel,
        listFocus,
        onOpenTasks,
        modifier = Modifier.padding(horizontal = Spacing.l),
    ) {
        item(key = "journal:head") { JournalHead(state, onOpenSettings) }
        item(key = "journal:capture") {
            Column {
                AddTaskRow(
                    today = state.today,
                    onAdd = viewModel::add,
                    courses = courses,
                    onLeave = { listFocus.requestFocus() },
                    placeholder = "Write a task for today…",
                )
            }
        }
        schedule(state)
        if (state.rows.valueOrNull != null && rows.isEmpty()) {
            item(key = "journal:clear") { EmptyState("Nothing due. A clear page.") }
        }
        item(key = "journal:gap") { Spacer(Modifier.height(Spacing.s)) }
    }
}

/** The head of the day's page: the day as a title, its date, the greeting and what is left. */
@Composable
private fun JournalHead(state: TodayUiState, onOpenSettings: () -> Unit) {
    val colors = Mizan.colors
    Column(Modifier.fillMaxWidth().padding(top = Spacing.m, bottom = Spacing.s)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            MizanMark(22.dp)
            Spacer(Modifier.weight(1f))
            Button("Settings", onOpenSettings, color = colors.textSecondary)
        }
        Text(
            state.today.format(LocalDate.Format { dayOfWeek(DayOfWeekNames.ENGLISH_FULL) }),
            Modifier.padding(top = Spacing.xl),
            style = Mizan.type.display,
        )
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = Spacing.xs)
                .drawBehind { drawRect(colors.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
                .padding(bottom = Spacing.m),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                state.today.format(LocalDate.Format { day(); chars(" "); monthName(MonthNames.ENGLISH_FULL); chars(" "); year() }) +
                    " · Week ${isoWeekNumber(state.today)}",
                Modifier.weight(1f),
                style = Mizan.type.numeric,
                color = colors.textSecondary,
            )
            ProgressMeter(state.progress)
        }
        if (state.greeting.isNotEmpty()) {
            Text(state.greeting + ".", Modifier.padding(start = Spacing.s, top = Spacing.l), style = Mizan.type.annotation.copy(fontSize = Mizan.type.heading.fontSize))
        }
        state.dayLeft?.let { DayLeftLine(it, Modifier.padding(top = 0.dp)) }
    }
}

/**
 * The day's schedule as journal entries: the time in the margin, the entry beside it, and
 * a sage line where the present falls between them. Past entries fade; the one under way
 * has its time in sage.
 */
private fun LazyListScope.schedule(state: TodayUiState) {
    val agenda = state.agenda ?: return
    item(key = "journal:schedule") {
        SectionHeader("Schedule", detail = agenda.items.size.takeIf { it > 0 }?.toString(), inset = false)
    }
    if (agenda.allDay.isNotEmpty()) {
        item(key = "journal:allday") {
            Text(
                "All day · " + agenda.allDay.joinToString(", "),
                Modifier.padding(start = Spacing.s, top = Spacing.s),
                style = Mizan.type.caption,
                color = Mizan.colors.textSecondary,
                maxLines = 3,
            )
        }
    }
    if (agenda.items.isEmpty()) {
        item(key = "journal:noschedule") { EmptyState("Nothing scheduled.") }
        return
    }
    val nowMinute = state.now.time.minutesOfDay()
    // The present goes before the first entry that hasn't started, unless one is under way.
    val nowAt = if (agenda.items.any { it.current }) -1 else agenda.items.indexOfFirst { it.startMinute > nowMinute }
    agenda.items.forEachIndexed { i, entry ->
        if (i == nowAt) item(key = "journal:now") { NowLine(minuteLabel(nowMinute)) }
        item(key = "journal:${entry.key}") { ScheduleEntry(entry) }
    }
    if (nowAt == -1 && agenda.items.none { it.current } && agenda.items.last().endMinute <= nowMinute) {
        item(key = "journal:now") { NowLine(minuteLabel(nowMinute)) }
    }
}

@Composable
private fun ScheduleEntry(entry: AgendaItem) {
    val colors = Mizan.colors
    val ink = if (entry.past) colors.textTertiary else colors.textPrimary
    val deadline = entry.kind == AgendaKind.Deadline
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .drawBehind {
                drawRect(colors.separator, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
                if (entry.current) drawRect(colors.accent, Offset(0f, size.height * 0.2f), Size(Stroke.mark.toPx(), size.height * 0.6f))
            }
            .padding(start = Spacing.s, top = Spacing.s, bottom = Spacing.s),
        verticalAlignment = Alignment.Top,
    ) {
        // The margin: when it starts, and when it ends in fainter ink.
        Column(Modifier.width(56.dp)) {
            Text(minuteLabel(entry.startMinute), style = Mizan.type.numeric, color = if (entry.current) colors.accent else ink)
            if (!deadline) Text(minuteLabel(entry.endMinute), style = Mizan.type.numeric, color = colors.textTertiary)
        }
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CourseMark(entry.courseId, Modifier.padding(end = 6.dp))
                Text(entry.title, style = if (entry.current) Mizan.type.bodyStrong else Mizan.type.body, color = ink)
            }
            val note = listOfNotNull(kindLabel(entry.kind), entry.detail).joinToString(" · ")
            if (note.isNotEmpty()) Text(note, Modifier.padding(top = Spacing.xxs), style = Mizan.type.caption, color = colors.textSecondary)
        }
    }
}

/** Where the present falls on the day: the time in sage, and a fine sage rule across. */
@Composable
private fun NowLine(time: String) {
    val accent = Mizan.colors.accent
    Row(Modifier.fillMaxWidth().padding(start = Spacing.s).height(24.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(time, Modifier.width(56.dp), style = Mizan.type.numeric, color = accent)
        Box(Modifier.weight(1f).height(Stroke.hairline).drawBehind { drawRect(accent) })
    }
}

private fun kindLabel(kind: AgendaKind): String? = when (kind) {
    AgendaKind.Class -> null
    AgendaKind.Appointment -> null
    AgendaKind.Exam -> "Exam"
    AgendaKind.Study -> "Planned study"
    AgendaKind.Deadline -> "Due"
}

private fun minuteLabel(minute: Int): String {
    val m = minute.coerceIn(0, 24 * 60)
    return "${(m / 60).toString().padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}"
}
