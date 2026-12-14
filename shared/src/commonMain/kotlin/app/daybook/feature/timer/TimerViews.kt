package app.daybook.feature.timer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.Card
import app.daybook.designsystem.Chip
import app.daybook.designsystem.Icon
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.Notice
import app.daybook.designsystem.Radius
import app.daybook.designsystem.Sheet
import app.daybook.designsystem.SheetEnd
import app.daybook.designsystem.SheetLabel
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.Stroke
import androidx.compose.foundation.border
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import app.daybook.domain.StudyTimer
import app.daybook.domain.TimerPhase
import app.daybook.domain.formatDuration
import app.daybook.domain.repository.SettingsRepository
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import kotlin.time.Instant

/** The time, ticking each second while [timer] runs, so a countdown redraws. */
@Composable
private fun rememberNow(timer: StudyTimer?, controller: TimerController): Instant {
    var now by remember { mutableStateOf(controller.now()) }
    LaunchedEffect(timer) {
        now = controller.now()
        if (timer == null || timer.isPaused) return@LaunchedEffect
        while (true) {
            // Wake as the countdown passes its next whole second.
            val part = timer.remaining(now).inWholeMilliseconds % 1000
            delay(if (part == 0L) 1000L else part)
            now = controller.now()
        }
    }
    return now
}

private fun phaseLine(timer: StudyTimer): String = buildString {
    append(if (timer.phase == TimerPhase.Focus) "Focus" else "Break")
    if (timer.isPaused) append(" · paused")
}

private val PillShape = RoundedCornerShape(Radius.pill)

/** The pill's height, which the phone's pages leave clear above the dock. */
val TimerPillHeight = 40.dp

/**
 * On the phone, above the dock while a session runs: the phase, what it's for and the
 * time left. Tapping it opens the timer.
 */
@Composable
fun TimerPill(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val controller = koinInject<TimerController>()
    val timer by controller.timer.collectAsStateWithLifecycle()
    val t = timer ?: return
    val now = rememberNow(t, controller)
    val colors = Mizan.colors
    Row(
        modifier
            .shadow(if (colors.isDark) 8.dp else 4.dp, PillShape, ambientColor = Color.Black, spotColor = Color.Black)
            .clip(PillShape)
            .background(colors.elevated)
            .border(Stroke.hairline, colors.border, PillShape)
            .clickable(onClick = onOpen)
            .padding(horizontal = Spacing.l, vertical = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(MizanIcon.Timer, if (t.phase == TimerPhase.Focus) colors.accent else colors.textSecondary, size = 16.dp)
        Text(
            t.label?.let { "${phaseLine(t)} · $it" } ?: phaseLine(t),
            Modifier.weight(1f, fill = false).padding(horizontal = Spacing.s),
            style = Mizan.type.caption,
            color = colors.textSecondary,
            maxLines = 1,
        )
        Text(StudyTimer.format(t.remaining(now)), style = Mizan.type.numeric, color = colors.textPrimary)
    }
}

/** A thin bar of how far through the phase the timer is. */
@Composable
private fun PhaseProgress(fraction: Float, modifier: Modifier = Modifier) {
    val colors = Mizan.colors
    Box(modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(Radius.pill)).background(colors.track)) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(fraction.coerceIn(0f, 1f)).background(colors.accent))
    }
}

/**
 * The timer: the countdown and its controls while a session runs, otherwise a way to
 * start a free focus session. Sessions for plan items start from the plan.
 */
@Composable
fun TimerSheet(onDismiss: () -> Unit) {
    Sheet(onDismiss = onDismiss, title = "Study timer") { TimerPanel() }
}

/** The body of the timer, for the phone's sheet and the desktop's plan header. */
@Composable
fun TimerPanel(modifier: Modifier = Modifier) {
    val controller = koinInject<TimerController>()
    val timer by controller.timer.collectAsStateWithLifecycle()
    val message by controller.message.collectAsStateWithLifecycle()
    val colors = Mizan.colors
    Column(modifier) {
        message?.let { Notice(it, Modifier.padding(vertical = Spacing.s), onDismiss = controller::dismissMessage) }
        val t = timer
        if (t == null) {
            StartFocus(controller)
            SheetEnd()
            return@Column
        }
        val now = rememberNow(t, controller)
        Column(Modifier.fillMaxWidth().padding(vertical = Spacing.l), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(phaseLine(t).uppercase(), style = Mizan.type.label, color = if (t.phase == TimerPhase.Focus) colors.accent else colors.textTertiary)
            Text(
                StudyTimer.format(t.remaining(now)),
                Modifier.padding(vertical = Spacing.s),
                style = Mizan.type.numeric.copy(fontSize = 56.sp, lineHeight = 64.sp),
                color = if (t.isPaused) colors.textSecondary else colors.textPrimary,
            )
            t.label?.let { Text(it, style = Mizan.type.annotation, color = colors.textSecondary, maxLines = 2) }
            PhaseProgress(t.progress(now), Modifier.padding(top = Spacing.l))
            Text(
                when (t.phase) {
                    TimerPhase.Focus -> if (t.rest.inWholeMinutes > 0) "Then a ${formatDuration(t.rest.inWholeMinutes.toInt())} break." else "No break after this one."
                    TimerPhase.Break -> "${formatDuration(t.focus.inWholeMinutes.toInt())} of focus done."
                },
                Modifier.padding(top = Spacing.s),
                style = Mizan.type.caption,
                color = colors.textTertiary,
                maxLines = 2,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
            if (t.phase == TimerPhase.Focus) {
                if (t.isPaused) {
                    Button("Resume", onClick = controller::resume, style = ButtonStyle.Primary, icon = MizanIcon.Play, modifier = Modifier.weight(1f))
                } else {
                    Button("Pause", onClick = controller::pause, style = ButtonStyle.Secondary, icon = MizanIcon.Pause, modifier = Modifier.weight(1f))
                }
                val focused = t.loggableMinutes(now)
                Button(
                    if (t.itemId != null && focused > 0) "End · log ${formatDuration(focused)}" else "End",
                    onClick = controller::stop,
                    style = ButtonStyle.Secondary,
                    icon = MizanIcon.Stop,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Button("Back to work", onClick = controller::skipBreak, style = ButtonStyle.Primary, modifier = Modifier.weight(1f))
                Button("End", onClick = controller::stop, style = ButtonStyle.Secondary, icon = MizanIcon.Stop, modifier = Modifier.weight(1f))
            }
        }
        SheetEnd()
    }
}

private val FocusChoices = listOf(25, 50, 90)
private val BreakChoices = listOf(5, 10, 15)

/** Starting a session not tied to anything in the plan; its time isn't logged. */
@Composable
private fun StartFocus(controller: TimerController) {
    val settings = koinInject<SettingsRepository>()
    val prefs by settings.studyPreferences.collectAsStateWithLifecycle(null)
    val p = prefs ?: return
    var focus by remember(p.sessionMinutes) { mutableIntStateOf(p.sessionMinutes) }
    var rest by remember(p.breakMinutes) { mutableIntStateOf(p.breakMinutes) }
    val colors = Mizan.colors
    Text(
        "Work in focused stretches with a break between. Start one from a session in the plan to log the time against it.",
        Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.s),
        style = Mizan.type.body,
        color = colors.textSecondary,
        maxLines = 4,
    )
    SheetLabel("Focus")
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        (FocusChoices + p.sessionMinutes).distinct().sorted().forEach { m ->
            Chip(formatDuration(m), selected = focus == m, onClick = { focus = m })
        }
    }
    SheetLabel("Break")
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.s)) {
        (BreakChoices + p.breakMinutes + 0).distinct().sorted().forEach { m ->
            Chip(if (m == 0) "None" else formatDuration(m), selected = rest == m, onClick = { rest = m })
        }
    }
    Button(
        "Start ${formatDuration(focus)} of focus",
        onClick = { controller.start(focus, rest, null, null, null) },
        style = ButtonStyle.Primary,
        icon = MizanIcon.Play,
        modifier = Modifier.fillMaxWidth().padding(top = Spacing.xl),
    )
}

/** On the desktop, in the sidebar while a session runs: the countdown, and pause or end. */
@Composable
fun SidebarTimer(modifier: Modifier = Modifier) {
    val controller = koinInject<TimerController>()
    val timer by controller.timer.collectAsStateWithLifecycle()
    val message by controller.message.collectAsStateWithLifecycle()
    val colors = Mizan.colors
    val t = timer
    if (t == null) {
        message?.let {
            Text(it, modifier.padding(horizontal = Spacing.m, vertical = Spacing.s).clickable(onClick = controller::dismissMessage), style = Mizan.type.caption, color = colors.textSecondary, maxLines = 3)
        }
        return
    }
    val now = rememberNow(t, controller)
    Card(modifier) {
        Column(Modifier.padding(Spacing.m)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(phaseLine(t), Modifier.weight(1f), style = Mizan.type.captionStrong, color = if (t.phase == TimerPhase.Focus) colors.accent else colors.textSecondary)
                Text(StudyTimer.format(t.remaining(now)), style = Mizan.type.numeric, color = colors.textPrimary)
            }
            t.label?.let { Text(it, Modifier.padding(top = Spacing.xxs), style = Mizan.type.caption, color = colors.textSecondary, maxLines = 1) }
            PhaseProgress(t.progress(now), Modifier.padding(vertical = Spacing.s))
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                when {
                    t.phase == TimerPhase.Break -> Button("Back to work", onClick = controller::skipBreak)
                    t.isPaused -> Button("Resume", onClick = controller::resume)
                    else -> Button("Pause", onClick = controller::pause)
                }
                Button("End", onClick = controller::stop)
            }
        }
    }
}
