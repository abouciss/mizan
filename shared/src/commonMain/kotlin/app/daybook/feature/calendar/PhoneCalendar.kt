package app.daybook.feature.calendar

import kotlinx.datetime.daysUntil
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.AsyncContent
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.Checkbox
import app.daybook.designsystem.Chip
import app.daybook.designsystem.DockSpacer
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.GroupPosition
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.Radius
import app.daybook.designsystem.RoundButton
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.SegmentedControl
import app.daybook.designsystem.Sheet
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.designsystem.courseColor
import app.daybook.designsystem.groupCell
import app.daybook.domain.CalendarView
import app.daybook.domain.Deadline
import app.daybook.domain.EventTiming
import app.daybook.domain.formatLongDate
import app.daybook.domain.formatWeekdayShort
import app.daybook.domain.startOfWeek
import app.daybook.domain.timingAt
import app.daybook.feature.tasks.ActionNoticeHost
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.format
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.plus
import androidx.compose.runtime.key

/**
 * The calendar on a phone. The period is turned with the arrows or a sideways swipe;
 * the views are a switch the width of the screen. A day shows its week as a strip of
 * days above it; a month is a grid of days with a dot for each thing on them, and the
 * chosen day's agenda under it. What you tap opens in a sheet. New things are written
 * in a sheet too, opened from + or by holding an empty hour.
 */
@Composable
internal fun PhoneCalendar(state: CalendarUiState, viewModel: CalendarViewModel) {
    // What the new-item sheet opens with; null while it is closed.
    var draft by remember { mutableStateOf<TextFieldValue?>(null) }
    // A phone has no seven-column week: it opens on the day, and a week chosen on a wider
    // screen becomes days side by side.
    var opened by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.view) {
        if (state.view == CalendarView.Week) viewModel.setView(if (opened) CalendarView.Days else CalendarView.Day)
        opened = true
    }
    val actions = remember(viewModel) {
        CalendarActions(
            select = viewModel::select,
            openDay = viewModel::openDay,
            focusDay = viewModel::focusDay,
            startAt = { date, time ->
                viewModel.focusDay(date)
                if (viewModel.state.value.position.newKind.eventKind == null) viewModel.setNewKind(NewItemKind.Appointment)
                val text = viewModel.slotText(date, time)
                draft = TextFieldValue(text, TextRange(0))
            },
        )
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = Spacing.l)) {
            ScreenHeader(
                "Calendar",
                subtitle = state.title,
                compact = true,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                        if (!state.showsToday) Button("Today", onClick = viewModel::goToToday, style = ButtonStyle.Secondary)
                        RoundButton(MizanIcon.Add, "New event or deadline", onClick = { draft = TextFieldValue("") })
                    }
                },
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                RoundButton(MizanIcon.Back, "Earlier", onClick = { viewModel.step(-1) }, tonal = false)
                SegmentedControl(
                    CalendarView.phone,
                    state.view,
                    viewModel::setView,
                    label = { it.label },
                    fill = true,
                    modifier = Modifier.weight(1f).padding(horizontal = Spacing.xs),
                )
                RoundButton(MizanIcon.Forward, "Later", onClick = { viewModel.step(1) }, tonal = false)
            }
            if (state.view == CalendarView.Day) DayStrip(state.anchor, state.today, viewModel::focusDay, Modifier.padding(top = Spacing.m))
            AsyncContent(state.content, onRetry = viewModel::retry, modifier = Modifier.weight(1f).padding(top = Spacing.s)) { content ->
                when (state.view) {
                    // Days scroll sideways by themselves; the list only up and down.
                    CalendarView.Days -> MultiDayGrid(content, state, actions, Modifier.fillMaxSize())
                    CalendarView.List -> PhoneList(content, state, viewModel, actions)
                    // A day and a month turn like pages: a sideways swipe is the next or previous one.
                    else -> Box(Modifier.fillMaxSize().swipeToStep { viewModel.step(it) }) {
                        if (state.view == CalendarView.Month) PhoneMonth(content, state, viewModel, actions)
                        else TimeGrid(content, state, actions, Modifier.fillMaxSize())
                    }
                }
            }
        }
        ActionNoticeHost(state.notice, viewModel.interactions)
    }
    if (state.hasSelection) CalendarDetails(state, viewModel, onDone = {}, Modifier)
    draft?.let { start -> NewItemSheet(state, viewModel, start, onDismiss = { draft = null }) }
}

/** The anchor's week, a pill a day: the chosen day in sage, today ringed. */
@Composable
private fun DayStrip(anchor: LocalDate, today: LocalDate, onPick: (LocalDate) -> Unit, modifier: Modifier = Modifier) {
    val colors = Mizan.colors
    val monday = anchor.startOfWeek()
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        for (i in 0 until 7) {
            val date = monday.plus(i, DateTimeUnit.DAY)
            val chosen = date == anchor
            val shape = RoundedCornerShape(Radius.large)
            Column(
                Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(if (chosen) colors.accent else colors.card)
                    .then(if (date == today && !chosen) Modifier.border(1.5.dp, colors.accent, shape) else Modifier)
                    .clickable(role = Role.Button) { onPick(date) }
                    .padding(vertical = Spacing.s),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    date.format(LocalDate.Format { dayOfWeek(DayOfWeekNames.ENGLISH_ABBREVIATED) }),
                    style = Mizan.type.caption,
                    color = if (chosen) colors.onAccent else colors.textSecondary,
                )
                Text(date.day.toString(), style = Mizan.type.bodyStrong, color = if (chosen) colors.onAccent else colors.textPrimary)
            }
        }
    }
}

/**
 * A month on a phone: the days as a grid of numbers, each with a dot for what is on it
 * (an event's course colour, or the plain ink of something due), and the chosen day's
 * agenda beneath, in a card. Tapping a day chooses it.
 */
@Composable
private fun PhoneMonth(content: CalendarContent, state: CalendarUiState, viewModel: CalendarViewModel, actions: CalendarActions) {
    val colors = Mizan.colors
    val chosen = content.days.firstOrNull { it.date == state.anchor }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        // The weekday letters sit directly over their columns, a hair above the first
        // row's numbers, so labels and dates read as one grid.
        Row(Modifier.fillMaxWidth().padding(top = Spacing.s, bottom = Spacing.xxs)) {
            content.days.take(7).forEach { day ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(formatWeekdayShort(day.date).take(2), style = Mizan.type.caption, color = colors.textTertiary)
                }
            }
        }
        content.days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth()) {
                week.forEach { day -> MonthDay(day, chosen = day.date == state.anchor, onPick = { actions.select(null); actions.focusDay(day.date) }, Modifier.weight(1f)) }
            }
        }
        if (chosen != null) {
            SectionHeader(formatLongDate(chosen.date))
            DayAgenda(chosen, content, state, viewModel, actions)
        }
        DockSpacer()
    }
}

/** A week in the month grid: the day's circle, its dots, and room to tap. */
private val MonthRowHeight = 50.dp

@Composable
private fun MonthDay(day: CalendarDay, chosen: Boolean, onPick: () -> Unit, modifier: Modifier) {
    val colors = Mizan.colors
    val tones = (day.allDay + day.timed.filter { it.date == day.date }).map { courseColor(it.event.courseId) ?: colors.textSecondary } +
        day.deadlines.filterNot { it.deadline.isDone }.map { if (it.overdue) colors.danger else colors.textTertiary }
    Column(
        modifier
            .height(MonthRowHeight)
            .clip(RoundedCornerShape(Radius.large))
            .clickable(role = Role.Button, onClick = onPick)
            .alpha(if (day.inPeriod) 1f else 0.4f)
            .padding(top = Spacing.xxs),
        horizontalAlignment = Alignment.CenterHorizontally,
        // The number at the top of its cell, under its weekday, the dots beneath it.
        verticalArrangement = Arrangement.Top,
    ) {
        Box(
            Modifier
                .size(36.dp)
                .background(if (chosen) colors.accent else androidx.compose.ui.graphics.Color.Transparent, CircleShape)
                .then(if (day.isToday && !chosen) Modifier.border(1.5.dp, colors.accent, CircleShape) else Modifier),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                day.date.day.toString(),
                style = if (day.isToday || chosen) Mizan.type.bodyStrong else Mizan.type.body,
                color = when {
                    chosen -> colors.onAccent
                    day.isToday -> colors.accent
                    else -> colors.textPrimary
                },
            )
        }
        Row(Modifier.padding(top = 3.dp).heightIn(min = 5.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            tones.take(3).forEach { Box(Modifier.size(5.dp).background(it, CircleShape)) }
        }
    }
}

/** A day's events and what is due on it, on one card; each opens in a sheet. */
/**
 * The list, as the iPhone calendar's: every day from the anchor that has something on it,
 * one after another, its date pinned at the top while you scroll through it. Six weeks at a
 * time; the arrows, or the buttons at either end, read the six before or after.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PhoneList(content: CalendarContent, state: CalendarUiState, viewModel: CalendarViewModel, actions: CalendarActions) {
    val colors = Mizan.colors
    val list = rememberLazyListState()
    LaunchedEffect(content.from) { list.scrollToItem(0) }
    val days = content.days.filter { it.isToday || it.allDay.isNotEmpty() || it.timed.any { o -> o.date == it.date } || it.deadlines.isNotEmpty() }
    LazyColumn(Modifier.fillMaxSize(), state = list) {
        if (!state.showsToday && state.anchor > state.today) {
            item(key = "earlier") {
                Button("Earlier", onClick = { viewModel.step(-1) }, style = ButtonStyle.Plain, icon = MizanIcon.Back)
            }
        }
        days.forEach { day ->
            stickyHeader(key = "head:${day.date}") {
                Row(
                    Modifier.fillMaxWidth().background(colors.background).padding(top = Spacing.l, bottom = Spacing.s, start = Spacing.xs),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    // "Today" and "Tomorrow" by name, with their date beside; other days by their date.
                    val name = when (state.today.daysUntil(day.date)) {
                        0 -> "Today"
                        1 -> "Tomorrow"
                        else -> null
                    }
                    Text(name ?: formatLongDate(day.date), style = Mizan.type.heading, color = if (day.isToday) colors.accent else colors.textPrimary)
                    if (name != null) Text("  " + formatLongDate(day.date), style = Mizan.type.caption, color = colors.textSecondary)
                }
            }
            item(key = "day:${day.date}") {
                Column { DayAgenda(day.copy(timed = day.timed.filter { it.date == day.date }), content, state, viewModel, actions, emptyText = "Nothing today.") }
            }
        }
        if (days.isEmpty()) item(key = "none") { EmptyState("Nothing in these six weeks.", Modifier.padding(top = Spacing.l)) }
        item(key = "later") {
            Button(
                "Show the next six weeks",
                onClick = { viewModel.step(1) },
                style = ButtonStyle.Secondary,
                modifier = Modifier.fillMaxWidth().padding(top = Spacing.xl),
            )
        }
        item(key = "end") { DockSpacer() }
    }
}

@Composable
private fun DayAgenda(
    day: CalendarDay,
    content: CalendarContent,
    state: CalendarUiState,
    viewModel: CalendarViewModel,
    actions: CalendarActions,
    /** Said instead of offering to add something, where a quiet day needs no button. */
    emptyText: String? = null,
) {
    val colors = Mizan.colors
    val events = day.allDay + day.timed
    val count = events.size + day.deadlines.size
    if (count == 0 && emptyText != null) {
        Text(emptyText, Modifier.padding(start = Spacing.xs, bottom = Spacing.s), style = Mizan.type.annotation, color = colors.textTertiary)
        return
    }
    if (count == 0) {
        EmptyState("Nothing on this day.") {
            Button("Add something", onClick = { actions.startAt(day.date, null) }, style = ButtonStyle.Secondary, icon = MizanIcon.Add)
        }
        return
    }
    var index = 0
    events.forEach { o ->
        val position = GroupPosition.of(index++, count)
        val past = o.timingAt(state.now) == EventTiming.Past
        Box(Modifier.groupCell(position, colors)) {
            ListRow(onClick = { actions.select(eventKey(o)) }, ruled = !position.isLast) {
                Row(Modifier.padding(vertical = Spacing.s).alpha(if (past) 0.6f else 1f), verticalAlignment = Alignment.CenterVertically) {
                    KindMark(o, Modifier.padding(end = Spacing.m))
                    Column(Modifier.weight(1f)) {
                        Text(o.title, maxLines = 2)
                        Text(
                            listOfNotNull(formatOccurrenceTime(o), o.kind.label, o.location).joinToString(" · "),
                            style = Mizan.type.caption,
                            color = if (o.key in content.conflicts) colors.danger else colors.textSecondary,
                            maxLines = 2,
                        )
                    }
                }
            }
        }
    }
    day.deadlines.forEach { item ->
        val position = GroupPosition.of(index++, count)
        val done = item.deadline.isDone
        Box(Modifier.groupCell(position, colors)) {
            ListRow(
                onClick = { actions.select(item.key) },
                ruled = !position.isLast,
                leading = {
                    Checkbox(done, onCheckedChange = {
                        when (val d = item.deadline) {
                            is Deadline.OfTask -> viewModel.toggleTask(d.id)
                            is Deadline.OfAssignment -> viewModel.toggleAssignment(d.id)
                        }
                    })
                },
            ) {
                Column(Modifier.padding(vertical = Spacing.s)) {
                    Text(
                        item.deadline.title,
                        style = if (done) Mizan.type.body.copy(textDecoration = TextDecoration.LineThrough) else Mizan.type.body,
                        color = if (done) colors.textTertiary else colors.textPrimary,
                        maxLines = 2,
                    )
                    Text(
                        listOfNotNull(
                            if (item.deadline is Deadline.OfAssignment) "Assignment" else "Task",
                            item.time?.let { "due $it" } ?: "by end of day",
                            item.courseName,
                        ).joinToString(" · "),
                        style = Mizan.type.caption,
                        color = if (item.overdue) colors.danger else colors.textSecondary,
                    )
                }
            }
        }
    }
}

/**
 * Something new for the calendar, in a sheet: what kind of thing, as chips, then one line
 * describing it ("Algebra lecture mon 9:00–10:30 every week #alg"), read back under the
 * field as it is understood. Done or Add puts it in; the sheet stays for the next one.
 */
@Composable
private fun NewItemSheet(state: CalendarUiState, viewModel: CalendarViewModel, start: TextFieldValue, onDismiss: () -> Unit) {
    val kind = state.position.newKind
    var text by remember { mutableStateOf(start) }
    val preview = if (text.text.isBlank()) null else viewModel.describe(text.text)
    val add = {
        if (viewModel.add(text.text)) {
            text = TextFieldValue("")
            onDismiss()
        }
    }
    Sheet(onDismiss = onDismiss, title = "New") {
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        ) {
            NewItemKind.entries.forEach { k -> Chip(k.label, selected = k == kind, onClick = { viewModel.setNewKind(k) }) }
        }
        TextField(
            value = text,
            onValueChange = { text = it },
            placeholder = when (kind) {
                NewItemKind.Task -> "Read chapter 4 #alg fri !!"
                NewItemKind.Assignment -> "Problem set 3 #alg fri 17:00"
                NewItemKind.Class -> "Algebra lecture mon 9:00–10:30 every week #alg"
                NewItemKind.Exam -> "Algebra midterm 18 jan 9:00–11:00 #alg"
                NewItemKind.Appointment -> "Dentist fri 14:00"
            },
            style = Mizan.type.entry,
            wrap = true,
            onSubmit = add,
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.l),
        )
        Text(
            preview ?: "On ${formatLongDate(state.anchor)} unless you write a day.",
            Modifier.padding(start = Spacing.xs, top = Spacing.s),
            style = Mizan.type.caption,
            color = if (preview != null) Mizan.colors.accent else Mizan.colors.textTertiary,
            maxLines = 3,
        )
        Button(
            "Add ${kind.label.lowercase()}",
            onClick = add,
            style = ButtonStyle.Primary,
            enabled = text.text.isNotBlank(),
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.l),
        )
        Spacer(Modifier.padding(bottom = Spacing.s))
    }
}
