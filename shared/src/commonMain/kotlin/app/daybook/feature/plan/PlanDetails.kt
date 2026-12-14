package app.daybook.feature.plan

import app.daybook.feature.timer.TimerController
import org.koin.compose.koinInject
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.MizanIcon
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Arrangement
import app.daybook.domain.formatTimeRange
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.MenuButton
import app.daybook.designsystem.MenuEntry
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.domain.formatDuration
import app.daybook.domain.formatWeekdayAndDay
import app.daybook.domain.model.Priority
import app.daybook.domain.planning.ItemPlan
import app.daybook.domain.planning.StudyPreferences
import app.daybook.domain.planning.WorkKind
import app.daybook.domain.planning.deadline
import app.daybook.domain.planning.explainItem
import app.daybook.domain.planning.formatStudyWindows
import app.daybook.feature.tasks.CommitField
import app.daybook.feature.tasks.Field
import kotlinx.datetime.DayOfWeek
import androidx.compose.foundation.layout.fillMaxWidth
import app.daybook.designsystem.LocalTouch

/*
 * The plan's side pane: one item's estimate, priority, progress and reasons, or the
 * study hours and session preferences. Fields save on Enter or when focus leaves.
 */

@Composable
internal fun PlanItemDetails(entry: ItemPlan, state: PlanUiState, viewModel: PlanViewModel, onDone: () -> Unit, modifier: Modifier) {
    val content = (state.content as? app.daybook.designsystem.Async.Ready)?.value ?: return
    val item = entry.item
    val colors = Mizan.colors
    var logKey by remember { mutableIntStateOf(0) }
    // Working on it now: a focus timer, its time logged against the item when it ends.
    val timer = koinInject<TimerController>()
    val running by timer.timer.collectAsStateWithLifecycle()
    Column(modifier.paneScroll()) {
        PaneTitle(item.title, listOfNotNull(item.kind.label, content.courseLabel(entry)).joinToString(" · "))

        state.selectedSession?.let { session ->
            Field("Session") {
                Text("${formatWeekdayAndDay(session.start.date)} ${formatTimeRange(session.start.time, session.end.time)}", style = Mizan.type.numeric)
                if (session.parts > 1) Text("  ${session.part} of ${session.parts}", color = colors.textTertiary)
            }
            Button(
                "Start a ${formatDuration(session.minutes)} focus timer",
                onClick = { timer.start(session.minutes, state.preferences.breakMinutes, item.title, item.id, item.courseId) },
                style = ButtonStyle.Primary,
                icon = MizanIcon.Timer,
                enabled = running == null,
                modifier = Modifier.padding(top = Spacing.xs),
            )
            Button(
                "Log ${formatDuration(session.minutes)} as done",
                onClick = { viewModel.logSession(session) },
                style = ButtonStyle.Secondary,
                modifier = Modifier.padding(vertical = Spacing.xs),
            )
            Spacer(Modifier.height(Spacing.s))
        } ?: Button(
            "Start a focus timer",
            onClick = { timer.start(state.preferences.sessionMinutes, state.preferences.breakMinutes, item.title, item.id, item.courseId) },
            style = ButtonStyle.Secondary,
            icon = MizanIcon.Timer,
            enabled = running == null,
            modifier = Modifier.padding(bottom = Spacing.s),
        )
        if (running != null) {
            Text(
                if (running?.itemId == item.id) "The timer is running for this." else "A timer is already running; end it to start another.",
                style = Mizan.type.caption,
                color = colors.textTertiary,
                maxLines = 2,
            )
        }

        Field(if (item.kind == WorkKind.Exam) "Exam" else "Due") { Text(deadline(item.deadline, state.today)) }
        Field("Estimate") {
            CommitField(
                key = item.id to item.estimateMinutes,
                initial = item.estimateMinutes?.let(::formatDuration).orEmpty(),
                placeholder = "e.g. 3h",
                onDone = onDone,
            ) { viewModel.setEstimate(item.id, it) }
        }
        Field("Logged") {
            Text(if (item.doneMinutes > 0) formatDuration(item.doneMinutes) else "Nothing yet", color = if (item.doneMinutes > 0) colors.textPrimary else colors.textTertiary)
        }
        Field("Log time") {
            CommitField(key = item.id to logKey, initial = "", placeholder = "e.g. 45m, today", onDone = onDone) { text ->
                if (viewModel.logTime(item.id, text)) logKey++
                false
            }
        }
        Field("Priority") {
            MenuButton(
                label = null,
                value = if (item.priority == Priority.None) "None" else item.priority.label,
                highlighted = item.priority != Priority.None,
                entries = Priority.entries.reversed().map { p ->
                    MenuEntry.Item(if (p == Priority.None) "None" else p.label, AppShortcuts.priority(p.level), checked = p == item.priority) {
                        viewModel.setPriority(item.id, p)
                    }
                },
            )
        }
        Field("Status") {
            val (text, danger) = statusText(entry)
            Text(text, color = if (danger) colors.danger else colors.textPrimary)
        }

        Spacer(Modifier.height(Spacing.m))
        Hairline()
        Text("Why", Modifier.padding(top = Spacing.m, bottom = Spacing.xs), style = Mizan.type.label, color = colors.textTertiary)
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            explainItem(content.plan, entry, state.today).forEach { Text(it, style = Mizan.type.caption, color = colors.textSecondary, maxLines = 6) }
        }

        if (entry.sessions.isNotEmpty()) {
            Text("Sessions", Modifier.padding(top = Spacing.m, bottom = Spacing.xs), style = Mizan.type.label, color = colors.textTertiary)
            entry.sessions.forEach { s ->
                Text(
                    "${formatWeekdayAndDay(s.start.date)}  ${formatTimeRange(s.start.time, s.end.time)}",
                    style = Mizan.type.numeric,
                    color = if (s.key == state.selectedSessionKey) colors.accent else colors.textSecondary,
                )
            }
        }
    }
}

@Composable
internal fun StudyHoursPane(prefs: StudyPreferences, viewModel: PlanViewModel, onDone: () -> Unit, modifier: Modifier) {
    val colors = Mizan.colors
    Column(modifier.paneScroll()) {
        PaneTitle("Study hours", "When you can study; empty means not that day.")
        for (day in DayOfWeek.entries) {
            val text = formatStudyWindows(prefs.hours[day].orEmpty())
            Field(dayName(day)) {
                CommitField(key = day to text, initial = text, placeholder = "None", onDone = onDone) { viewModel.setHours(day, it) }
            }
        }
        Spacer(Modifier.height(Spacing.m))
        Hairline()
        Spacer(Modifier.height(Spacing.s))
        DurationField("Session", prefs.sessionMinutes, onDone, viewModel) { copy(sessionMinutes = it) }
        DurationField("Shortest", prefs.minSessionMinutes, onDone, viewModel) { copy(minSessionMinutes = it) }
        DurationField("Break", prefs.breakMinutes, onDone, viewModel, allowZero = true) { copy(breakMinutes = it) }
        DurationField("Event gap", prefs.eventBufferMinutes, onDone, viewModel, allowZero = true) { copy(eventBufferMinutes = it) }
        DurationField("Daily limit", prefs.dailyLimitMinutes, onDone, viewModel, allowZero = true) { copy(dailyLimitMinutes = it) }
        DurationField("Per item", prefs.itemDailyLimitMinutes, onDone, viewModel) { copy(itemDailyLimitMinutes = it) }
        Text(
            "Sessions run up to the session length and never shorter than the shortest, with a break between them and a gap " +
                "before and after events. One item gets at most its per-item time a day, unless it needs more to finish in time.",
            Modifier.padding(top = Spacing.m),
            style = Mizan.type.caption,
            color = colors.textTertiary,
            maxLines = 6,
        )
        Button("Reset to defaults", onClick = { viewModel.resetPreferences() }, modifier = Modifier.padding(top = Spacing.m))
    }
}

@Composable
private fun DurationField(
    label: String,
    minutes: Int,
    onDone: () -> Unit,
    viewModel: PlanViewModel,
    allowZero: Boolean = false,
    apply: StudyPreferences.(Int) -> StudyPreferences,
) {
    val text = if (minutes == 0) "None" else formatDuration(minutes)
    Field(label) {
        CommitField(key = label to minutes, initial = text, placeholder = "e.g. 50m", onDone = onDone) {
            viewModel.setDuration(it, allowZero, apply)
        }
    }
}

private fun dayName(day: DayOfWeek): String =
    listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday")[day.ordinal]

/** A pane scrolls itself on a desktop; on a phone it is in a sheet, which scrolls it. */
@Composable
private fun Modifier.paneScroll(): Modifier =
    if (LocalTouch.current) fillMaxWidth().padding(horizontal = Spacing.xs) else padding(Spacing.l).verticalScroll(rememberScrollState())
