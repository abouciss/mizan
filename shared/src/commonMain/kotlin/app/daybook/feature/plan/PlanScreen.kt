package app.daybook.feature.plan

import app.daybook.feature.timer.TimerController
import app.daybook.feature.timer.TimerSheet
import org.koin.compose.koinInject
import app.daybook.feature.tasks.LocalFieldInset
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.AsyncContent
import app.daybook.designsystem.Button
import app.daybook.designsystem.CourseLabel
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ListRow
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.VerticalHairline
import app.daybook.designsystem.courseColor
import app.daybook.designsystem.floatingSurface
import app.daybook.designsystem.valueOrNull
import app.daybook.domain.formatDate
import app.daybook.domain.formatDuration
import app.daybook.domain.formatRelativeDate
import app.daybook.domain.formatTime
import app.daybook.domain.formatTimeRange
import app.daybook.domain.planning.ItemPlan
import app.daybook.domain.planning.PlanStatus
import app.daybook.domain.planning.PlannedSession
import app.daybook.domain.planning.WorkKind
import app.daybook.domain.planning.formatDeadlineShort
import app.daybook.feature.tasks.ActionNoticeHost
import app.daybook.feature.tasks.handleUndoKey
import kotlinx.datetime.daysUntil
import org.koin.compose.viewmodel.koinViewModel
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.ui.draw.clip
import app.daybook.designsystem.Card
import app.daybook.designsystem.DockSpacer
import app.daybook.designsystem.GroupPosition
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.Radius
import app.daybook.designsystem.RoundButton
import app.daybook.designsystem.Sheet
import app.daybook.designsystem.groupCell
import app.daybook.designsystem.rememberHaptics

private val SideBySideMinWidth = 840.dp
private val PaneWidth = 320.dp
/** Wide enough for "Tomorrow 17:00", the longest deadline label. */
private val TimeColumn = 112.dp

/**
 * The study plan: each day's sessions, what needs attention, and why. Keyboard, while
 * the list has focus: R replans from now, H opens study hours, Esc closes the pane.
 */
@Composable
fun PlanScreen(viewModel: PlanViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    if (LocalTouch.current) {
        PhonePlan(state, viewModel)
        return
    }
    val listFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { listFocus.requestFocus() }
    val paneOpen = state.showHours || state.selectedItem != null
    val back = { listFocus.requestFocus(); Unit }

    val timer = koinInject<TimerController>()
    val running by timer.timer.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize().onKeyEvent { handleUndoKey(it, viewModel.interactions.state.value, viewModel.interactions) }) {
        val sideBySide = maxWidth >= SideBySideMinWidth
        Row(Modifier.fillMaxSize()) {
            // Same reading width as Today and Tasks; the pane sits right beside the list.
            Column(Modifier.weight(1f, fill = false).widthIn(max = Dimension.contentMaxWidth).fillMaxHeight().padding(horizontal = Spacing.xl)) {
                ScreenHeader(
                    "Plan",
                    subtitle = subtitle(state),
                    trailing = {
                        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                            Button("Focus", onClick = {
                                timer.start(state.preferences.sessionMinutes, state.preferences.breakMinutes, null, null, null)
                            }, enabled = running == null, icon = MizanIcon.Timer)
                            Button("Study hours", onClick = { viewModel.toggleHours() })
                            Button("Replan", onClick = { viewModel.replan() })
                        }
                    },
                )
                Hairline()
                AsyncContent(state.content, onRetry = viewModel::retry, modifier = Modifier.weight(1f)) { content ->
                    PlanList(
                        content,
                        state,
                        viewModel,
                        Modifier
                            .fillMaxSize()
                            .focusRequester(listFocus)
                            .focusable()
                            .onKeyEvent { handlePlanKey(it, viewModel) },
                    )
                }
            }
            val ready = state.content.valueOrNull
            if (sideBySide && paneOpen) {
                VerticalHairline()
                Pane(state, viewModel, back, Modifier.width(PaneWidth).fillMaxHeight())
            } else if (sideBySide && ready != null && ready.days.isNotEmpty()) {
                VerticalHairline()
                PlanOverview(ready, state, Modifier.width(PaneWidth).fillMaxHeight())
            }
        }
        if (!sideBySide && paneOpen) {
            Pane(
                state,
                viewModel,
                back,
                Modifier.align(Alignment.TopEnd).padding(Spacing.l).width(PaneWidth).fillMaxHeight().floatingSurface(Mizan.colors),
            )
        }
        ActionNoticeHost(state.notice, viewModel.interactions)
    }
}

@Composable
private fun Pane(state: PlanUiState, viewModel: PlanViewModel, onDone: () -> Unit, modifier: Modifier) {
    val item = state.selectedItem
    when {
        item != null -> PlanItemDetails(item, state, viewModel, onDone, modifier)
        state.showHours -> StudyHoursPane(state.preferences, viewModel, onDone, modifier)
    }
}

private fun subtitle(state: PlanUiState): String? {
    val content = (state.content as? app.daybook.designsystem.Async.Ready)?.value ?: return null
    val plan = content.plan
    if (plan.items.none { it.rank != null }) return null
    val days = content.days.size
    val parts = mutableListOf("${formatDuration(plan.plannedMinutes)} over $days ${if (days == 1) "day" else "days"}")
    if (plan.shortMinutes > 0) parts += "${formatDuration(plan.shortMinutes)} short"
    return parts.joinToString(" · ")
}

private fun handlePlanKey(event: KeyEvent, viewModel: PlanViewModel): Boolean {
    if (event.type != KeyEventType.KeyDown || event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) return false
    when (event.key) {
        Key.R -> viewModel.replan()
        Key.H -> viewModel.toggleHours()
        Key.Escape -> {
            if (viewModel.state.value.selectedItemId != null) viewModel.select(null)
            else if (viewModel.state.value.showHours) viewModel.toggleHours()
            else return false
        }
        else -> return false
    }
    return true
}

@Composable
private fun PlanList(content: PlanContent, state: PlanUiState, viewModel: PlanViewModel, modifier: Modifier) {
    val today = state.today
    LazyColumn(modifier, contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = Spacing.xxl)) {
        // With nothing planned there is nothing to explain; the empty state says what to do.
        if (content.plan.items.isNotEmpty()) item(key = "why") { Why(content) }
        if (content.plan.items.isEmpty()) {
            item(key = "empty") {
                EmptyState("Nothing to plan yet. Give an assignment or an exam an estimate, or a task a due date and an estimate.")
            }
        }
        if (content.attention.isNotEmpty()) {
            item(key = "attention-header") {
                SectionHeader("Needs attention", detail = content.attention.size.toString(), color = Mizan.colors.danger, inset = false)
            }
            items(content.attention, key = { "attention:" + it.item.id }) { entry ->
                ItemRow(entry, content, state, viewModel)
            }
        }
        for (day in content.days) {
            item(key = "day:${day.date}") {
                // Today and tomorrow are named as well as dated.
                val label = if (today.daysUntil(day.date) in 0..1) "${formatRelativeDate(day.date, today)} · ${formatDate(day.date, today)}" else formatDate(day.date, today)
                SectionHeader(label, detail = formatDuration(day.minutes), inset = false)
            }
            items(day.sessions, key = { "session:" + it.key }) { session ->
                SessionRow(session, content, state, viewModel)
            }
        }
        if (content.onTrack.isNotEmpty()) {
            item(key = "ontrack-header") { SectionHeader("On track", detail = content.onTrack.size.toString(), inset = false) }
            items(content.onTrack, key = { "ontrack:" + it.item.id }) { entry -> ItemRow(entry, content, state, viewModel) }
        }
    }
}

/** The plan's reasons, as a short paragraph of lines. */
@Composable
private fun Why(content: PlanContent) {
    Column(Modifier.fillMaxWidth().padding(start = Spacing.s, end = Spacing.s, top = Spacing.m, bottom = Spacing.s), verticalArrangement = Arrangement.spacedBy(Spacing.xxs)) {
        for (line in content.explanation) Text(line, style = Mizan.type.caption, color = Mizan.colors.textSecondary, maxLines = 3)
        Text("Planned at ${formatTime(content.plannedAt.time)}.", style = Mizan.type.caption, color = Mizan.colors.textTertiary)
    }
}

@Composable
private fun SessionRow(session: PlannedSession, content: PlanContent, state: PlanUiState, viewModel: PlanViewModel) {
    val entry = content.item(session.itemId) ?: return
    val colors = Mizan.colors
    val past = session.end <= state.now
    val current = !past && session.start <= state.now
    val selected = state.selectedSessionKey == session.key
    ListRow(
        selected = selected,
        onClick = { viewModel.select(session.itemId, session.key) },
        trailing = {
            KindWord(entry)
            content.courseLabel(entry)?.let { CourseLabel(entry.item.courseId, it) }
            if (session.parts > 1) {
                Text("${session.part}/${session.parts}", Modifier.padding(start = Spacing.s), style = Mizan.type.numeric, color = colors.textTertiary)
            }
        },
    ) {
        Text(
            formatTimeRange(session.start.time, session.end.time),
            Modifier.width(TimeColumn),
            style = Mizan.type.numeric,
            color = when {
                current -> colors.accent
                past -> colors.textTertiary
                else -> colors.textSecondary
            },
        )
        Text(
            entry.item.title,
            Modifier.weight(1f),
            color = if (past) colors.textTertiary else colors.textPrimary,
            maxLines = 1,
        )
    }
}

/** Exams say so in words, as on Today and the calendar; other kinds need no marker here. */
@Composable
private fun KindWord(entry: ItemPlan) {
    if (entry.item.kind == WorkKind.Exam) Text("Exam", style = Mizan.type.label, color = Mizan.colors.textSecondary)
}

@Composable
private fun ItemRow(entry: ItemPlan, content: PlanContent, state: PlanUiState, viewModel: PlanViewModel) {
    val colors = Mizan.colors
    val (status, danger) = statusText(entry)
    ListRow(
        selected = state.selectedItemId == entry.item.id && state.selectedSessionKey == null,
        onClick = { viewModel.select(entry.item.id) },
        trailing = {
            KindWord(entry)
            content.courseLabel(entry)?.let { CourseLabel(entry.item.courseId, it) }
            Text(status, style = Mizan.type.caption, color = if (danger) colors.danger else colors.textTertiary)
        },
    ) {
        Text(formatDeadlineShort(entry.item.deadline, state.today), Modifier.width(TimeColumn), style = Mizan.type.numeric, color = colors.textTertiary, maxLines = 1)
        Text(entry.item.title, Modifier.weight(1f), maxLines = 1)
    }
}

/**
 * Beside the plan while nothing is selected: how full each day is against the daily
 * limit, split by course, and how the planned time divides between courses.
 */
@Composable
private fun PlanOverview(content: PlanContent, state: PlanUiState, modifier: Modifier) {
    val colors = Mizan.colors
    val limit = state.preferences.dailyLimitMinutes.coerceAtLeast(1)
    Column(modifier.verticalScroll(rememberScrollState()).padding(horizontal = Spacing.l, vertical = Spacing.xl)) {
        OverviewBody(content, state)
    }
}

/** How full each day is against the limit, by course, then the planned time by course. */
@Composable
private fun OverviewBody(content: PlanContent, state: PlanUiState) {
    val colors = Mizan.colors
    val limit = state.preferences.dailyLimitMinutes.coerceAtLeast(1)
    val touch = LocalTouch.current
    fun courseOf(s: PlannedSession) = content.item(s.itemId)?.item?.courseId
    run {
        SectionHeader("By day", detail = "limit ${formatDuration(limit)}", inset = false)
        content.days.forEach { day ->
            Row(Modifier.fillMaxWidth().heightIn(min = if (touch) 36.dp else 26.dp).padding(horizontal = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                Text(formatRelativeDate(day.date, state.today), Modifier.width(76.dp), style = Mizan.type.caption, color = colors.textSecondary)
                // One segment per course, in its colour, on a track as long as the daily limit.
                Row(
                    Modifier
                        .weight(1f)
                        .height(if (touch) 8.dp else 6.dp)
                        .clip(RoundedCornerShape(if (touch) Radius.pill else 1.dp))
                        .background(colors.border.copy(alpha = 0.5f)),
                ) {
                    day.sessions.groupBy(::courseOf).forEach { (courseId, sessions) ->
                        val share = sessions.sumOf { it.minutes }.toFloat() / maxOf(limit, day.minutes)
                        Box(Modifier.weight(share).fillMaxHeight().background(courseColor(courseId) ?: colors.textTertiary))
                    }
                    val rest = 1f - day.minutes.toFloat() / maxOf(limit, day.minutes)
                    if (rest > 0f) Spacer(Modifier.weight(rest))
                }
                Text(formatDuration(day.minutes), Modifier.width(56.dp), style = Mizan.type.numeric.copy(textAlign = TextAlign.End), color = colors.textSecondary)
            }
        }
        SectionHeader("By course", inset = false, modifier = Modifier.padding(top = Spacing.l))
        content.plan.sessions.groupBy(::courseOf).map { (courseId, s) -> courseId to s.sumOf { it.minutes } }
            .sortedByDescending { it.second }
            .forEach { (courseId, minutes) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 26.dp).padding(horizontal = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(14.dp)) { CourseMark(courseId) }
                    Text(courseId?.let { content.records.courses[it]?.name } ?: "No course", Modifier.weight(1f), style = Mizan.type.caption, color = colors.textPrimary)
                    Text(formatDuration(minutes), style = Mizan.type.numeric, color = colors.textSecondary)
                }
            }
    }
}

/** Short status for a row, and whether it is a problem. */
internal fun statusText(entry: ItemPlan): Pair<String, Boolean> = when (entry.status) {
    PlanStatus.Planned -> "${formatDuration(entry.plannedMinutes)} planned" to false
    PlanStatus.Partial -> "${formatDuration(entry.shortMinutes)} short" to true
    PlanStatus.NotPlanned -> "Doesn't fit" to true
    PlanStatus.Overdue -> "Overdue" to true
    PlanStatus.NoEstimate -> "No estimate" to false
    PlanStatus.Done -> "All logged" to false
}

@Composable
internal fun PaneTitle(text: String, sub: String?) {
    Column(Modifier.fillMaxWidth().padding(bottom = Spacing.s)) {
        Text(text, style = Mizan.type.heading)
        sub?.let { Text(it, style = Mizan.type.caption, color = Mizan.colors.textTertiary) }
    }
    Hairline()
    Spacer(Modifier.height(Spacing.s))
}

/**
 * The plan on a phone: the title with Study hours and Replan as round buttons, why the
 * plan is as it is on a card, what needs attention, then each day's sessions as a card
 * of two-line rows and how the days fill up. What you tap opens in a sheet.
 */
@Composable
private fun PhonePlan(state: PlanUiState, viewModel: PlanViewModel) {
    val haptics = rememberHaptics()
    val today = state.today
    var timerOpen by remember { mutableStateOf(false) }
    if (timerOpen) TimerSheet(onDismiss = { timerOpen = false })
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(horizontal = Spacing.l)) {
            ScreenHeader(
                "Plan",
                subtitle = subtitle(state),
                compact = true,
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
                        RoundButton(MizanIcon.Timer, "Study timer", onClick = { timerOpen = true })
                        RoundButton(MizanIcon.Clock, "Study hours", onClick = { viewModel.toggleHours() })
                        RoundButton(MizanIcon.Replan, "Replan", onClick = { haptics.confirm(); viewModel.replan() })
                    }
                },
            )
            AsyncContent(state.content, onRetry = viewModel::retry, modifier = Modifier.weight(1f)) { content ->
                LazyColumn(Modifier.fillMaxSize()) {
                    if (content.plan.items.isEmpty()) {
                        item(key = "empty") {
                            EmptyState("Nothing to plan yet. Give an assignment or an exam an estimate, or a task a due date and an estimate.")
                        }
                    } else {
                        item(key = "why") {
                            Card(Modifier.padding(top = Spacing.xs)) { Box(Modifier.padding(horizontal = Spacing.s, vertical = Spacing.xs)) { Why(content) } }
                        }
                    }
                    if (content.attention.isNotEmpty()) {
                        item(key = "attention-header") {
                            SectionHeader("Needs attention", detail = content.attention.size.toString(), color = Mizan.colors.danger)
                        }
                        groupedItems(content.attention, { "attention:" + it.item.id }) { entry, ruled -> TouchItemRow(entry, content, state, viewModel, ruled) }
                    }
                    for (day in content.days) {
                        item(key = "day:${day.date}") {
                            val label = if (today.daysUntil(day.date) in 0..1) "${formatRelativeDate(day.date, today)} · ${formatDate(day.date, today)}" else formatDate(day.date, today)
                            SectionHeader(label, detail = formatDuration(day.minutes))
                        }
                        groupedItems(day.sessions, { "session:" + it.key }) { session, ruled -> TouchSessionRow(session, content, state, viewModel, ruled) }
                    }
                    if (content.onTrack.isNotEmpty()) {
                        item(key = "ontrack-header") { SectionHeader("On track", detail = content.onTrack.size.toString()) }
                        groupedItems(content.onTrack, { "ontrack:" + it.item.id }) { entry, ruled -> TouchItemRow(entry, content, state, viewModel, ruled) }
                    }
                    if (content.days.isNotEmpty()) {
                        item(key = "overview") {
                            Card(Modifier.padding(top = Spacing.l)) { Column(Modifier.padding(horizontal = Spacing.s, vertical = Spacing.xs)) { OverviewBody(content, state) } }
                        }
                    }
                    item(key = "end") { DockSpacer() }
                }
            }
        }
        ActionNoticeHost(state.notice, viewModel.interactions)
    }
    val item = state.selectedItem
    when {
        item != null -> Sheet(onDismiss = { viewModel.select(null) }, title = if (state.selectedSession != null) "Session" else item.item.kind.label) {
            CompositionLocalProvider(LocalFieldInset provides 0.dp) { PlanItemDetails(item, state, viewModel, onDone = {}, Modifier) }
        }
        state.showHours -> Sheet(onDismiss = { viewModel.toggleHours() }, title = "Study hours") {
            CompositionLocalProvider(LocalFieldInset provides 0.dp) { StudyHoursPane(state.preferences, viewModel, onDone = {}, Modifier) }
        }
    }
}

/** Rows that together make one card, each knowing whether a rule closes it. */
private fun <T> LazyListScope.groupedItems(list: List<T>, key: (T) -> Any, row: @Composable (T, Boolean) -> Unit) {
    itemsIndexed(list, key = { _, it -> key(it) }) { i, entry ->
        val position = GroupPosition.of(i, list.size)
        Box(Modifier.groupCell(position, Mizan.colors)) { row(entry, !position.isLast) }
    }
}

@Composable
private fun TouchSessionRow(session: PlannedSession, content: PlanContent, state: PlanUiState, viewModel: PlanViewModel, ruled: Boolean) {
    val entry = content.item(session.itemId) ?: return
    val colors = Mizan.colors
    val past = session.end <= state.now
    val current = !past && session.start <= state.now
    ListRow(onClick = { viewModel.select(session.itemId, session.key) }, ruled = ruled) {
        Row(Modifier.padding(vertical = Spacing.s), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(entry.item.title, color = if (past) colors.textTertiary else colors.textPrimary, maxLines = 2)
                Text(
                    listOfNotNull(
                        formatTimeRange(session.start.time, session.end.time),
                        "Exam".takeIf { entry.item.kind == WorkKind.Exam },
                        content.courseLabel(entry),
                        "${session.part}/${session.parts}".takeIf { session.parts > 1 },
                    ).joinToString(" · "),
                    style = Mizan.type.caption,
                    color = if (current) colors.accent else colors.textSecondary,
                )
            }
            CourseMark(entry.item.courseId, Modifier.padding(start = Spacing.s))
        }
    }
}

@Composable
private fun TouchItemRow(entry: ItemPlan, content: PlanContent, state: PlanUiState, viewModel: PlanViewModel, ruled: Boolean) {
    val colors = Mizan.colors
    val (status, danger) = statusText(entry)
    ListRow(onClick = { viewModel.select(entry.item.id) }, ruled = ruled) {
        Column(Modifier.padding(vertical = Spacing.s)) {
            Text(entry.item.title, maxLines = 2)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    listOfNotNull(formatDeadlineShort(entry.item.deadline, state.today), content.courseLabel(entry)).joinToString(" · ") + "  ·  ",
                    style = Mizan.type.caption,
                    color = colors.textSecondary,
                )
                Text(status, style = Mizan.type.caption, color = if (danger) colors.danger else colors.textTertiary)
            }
        }
    }
}
