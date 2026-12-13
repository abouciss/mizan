package app.daybook.feature.calendar

import androidx.compose.foundation.background
import app.daybook.domain.EventTiming
import app.daybook.domain.timingAt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Stroke
import app.daybook.designsystem.Text
import app.daybook.domain.MinLayoutMinutes
import app.daybook.domain.MinutesPerDay
import app.daybook.domain.formatTime
import app.daybook.domain.formatWeekdayShort
import app.daybook.domain.minutesOfDay
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime

/*
 * Day and week views: an all-day strip (all-day events, then what's due) over a
 * scrolling 24-hour grid where timed events are laid out side by side when they
 * overlap. Double-clicking an empty slot starts a new event there.
 */

private val HourHeight = 44.dp
private val GutterWidth = 48.dp

/** Lines an all-day strip shows per day in a week before collapsing into "+N more". */
private const val WeekStripLines = 3

/** Callbacks shared by the time grid and the month grid. */
internal class CalendarActions(
    val select: (String?) -> Unit,
    val openDay: (LocalDate) -> Unit,
    val focusDay: (LocalDate) -> Unit,
    /** Start a new item at a date (and time, in the grid). */
    val startAt: (LocalDate, LocalTime?) -> Unit,
)

@Composable
internal fun TimeGrid(content: CalendarContent, state: CalendarUiState, actions: CalendarActions, modifier: Modifier = Modifier) {
    val days = content.days
    val single = days.size == 1
    Column(modifier) {
        if (!single) {
            Row(Modifier.fillMaxWidth().padding(start = GutterWidth)) {
                days.forEach { day -> DayHeader(day, state.anchor == day.date, actions, Modifier.weight(1f)) }
            }
        }
        AllDayStrip(content, state, actions, if (single) Int.MAX_VALUE else WeekStripLines)
        Hairline()
        Hours(content, state, actions, Modifier.weight(1f))
    }
}

@Composable
private fun DayHeader(day: CalendarDay, focused: Boolean, actions: CalendarActions, modifier: Modifier) {
    val colors = Daybook.colors
    Row(
        modifier
            .height(28.dp)
            .clickable(role = Role.Button, onClickLabel = "Show this day") { actions.openDay(day.date) }
            .padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(formatWeekdayShort(day.date), style = Daybook.type.caption, color = if (day.isToday) colors.accent else colors.textSecondary)
        Text(
            day.date.day.toString(),
            style = Daybook.type.numeric.copy(fontWeight = if (day.isToday || focused) FontWeight.SemiBold else FontWeight.Normal),
            color = if (day.isToday) colors.accent else colors.textPrimary,
        )
    }
}

/** All-day events and deadlines per day, above the hours. */
@Composable
private fun AllDayStrip(content: CalendarContent, state: CalendarUiState, actions: CalendarActions, maxLines: Int) {
    val selected = state.position.selectedKey
    val anyItems = content.days.any { it.allDay.isNotEmpty() || it.deadlines.isNotEmpty() }
    Row(Modifier.fillMaxWidth().heightIn(min = if (anyItems) 0.dp else Spacing.s).padding(vertical = if (anyItems) Spacing.xs else 0.dp)) {
        Box(Modifier.width(GutterWidth)) {
            if (anyItems) Text("All day", Modifier.padding(top = 2.dp), style = Daybook.type.caption, color = Daybook.colors.textTertiary)
        }
        content.days.forEach { day ->
            Column(Modifier.weight(1f).padding(horizontal = Spacing.xxs)) {
                val total = day.allDay.size + day.deadlines.size
                val room = if (total > maxLines) maxLines - 1 else maxLines
                var shown = 0
                day.allDay.forEach { o ->
                    if (shown++ < room) {
                        EventLine(
                            o,
                            selected = selected == eventKey(o),
                            conflict = false,
                            past = o.timingAt(state.now) == EventTiming.Past,
                            modifier = Modifier.clickable { actions.select(eventKey(o)) },
                        )
                    }
                }
                day.deadlines.forEach { item ->
                    if (shown++ < room) DeadlineLine(item, selected == item.key, Modifier.clickable { actions.select(item.key) })
                }
                if (total > room) {
                    Text(
                        "+${total - room} more",
                        Modifier.height(LineHeight).clickable { actions.openDay(day.date) }.padding(horizontal = Spacing.xs),
                        style = Daybook.type.caption,
                        color = Daybook.colors.textSecondary,
                    )
                }
            }
        }
    }
}

/**
 * The scrolling 24-hour grid. Opens at the period's first event or 08:00, whichever is
 * earlier, moved down only as far as needed to show the current time when today is in view.
 */
@Composable
private fun Hours(content: CalendarContent, state: CalendarUiState, actions: CalendarActions, modifier: Modifier) {
    val colors = Daybook.colors
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val pxPerMinute = with(density) { HourHeight.toPx() } / 60f

    LaunchedEffect(content.from, content.to, scroll.viewportSize) {
        if (scroll.viewportSize == 0) return@LaunchedEffect
        val visibleMinutes = (scroll.viewportSize / pxPerMinute).toInt()
        val earliest = content.days.flatMap { it.placed }.minOfOrNull { it.startMinute }
        var target = minOf(earliest ?: (8 * 60), 8 * 60) - 30
        if (content.days.any { it.isToday }) target = maxOf(target, state.now.time.minutesOfDay() + 60 - visibleMinutes)
        scroll.scrollTo((target.coerceAtLeast(0) * pxPerMinute).toInt())
    }

    Box(modifier.fillMaxWidth().verticalScroll(scroll)) {
        Row(Modifier.fillMaxWidth().height(HourHeight * 24)) {
            Box(Modifier.width(GutterWidth).fillMaxHeight()) {
                val nowMinute = state.now.time.minutesOfDay()
                val showsNow = content.days.any { it.isToday }
                for (hour in 1 until 24) {
                    // The current time takes the place of an hour label it would collide with.
                    if (showsNow && kotlin.math.abs(nowMinute - hour * 60) < 20) continue
                    Text(
                        formatTime(LocalTime(hour, 0)),
                        Modifier.offset(y = HourHeight * hour - 8.dp).padding(end = Spacing.s),
                        style = Daybook.type.numeric,
                        color = colors.textTertiary,
                    )
                }
            }
            content.days.forEach { day ->
                DayColumn(day, content, state, actions, pxPerMinute, Modifier.weight(1f).fillMaxHeight())
            }
        }
        if (content.days.any { it.isToday }) NowMarker(state.now.time.minutesOfDay(), pxPerMinute)
    }
}

/**
 * The current time across the whole period: its time in the gutter and a faint line
 * over every day, drawn over the stronger line and dot in today's own column.
 */
@Composable
private fun NowMarker(minute: Int, pxPerMinute: Float) {
    val colors = Daybook.colors
    val y = (minute * pxPerMinute).toDp()
    Text(
        formatTime(LocalTime(minute / 60, minute % 60)),
        Modifier.offset(y = y - 8.dp).width(GutterWidth).padding(end = Spacing.s),
        style = Daybook.type.numeric,
        color = colors.accent,
    )
    Box(Modifier.padding(start = GutterWidth).offset(y = y).fillMaxWidth().height(Stroke.hairline).background(colors.accent.copy(alpha = 0.35f)))
}

@Composable
private fun DayColumn(
    day: CalendarDay,
    content: CalendarContent,
    state: CalendarUiState,
    actions: CalendarActions,
    pxPerMinute: Float,
    modifier: Modifier,
) {
    val colors = Daybook.colors
    val selected = state.position.selectedKey
    BoxWithConstraints(
        modifier
            .drawBehind {
                val line = Stroke.hairline.toPx()
                drawRect(colors.separator, size = size.copy(width = line))
                for (hour in 1 until 24) {
                    val y = hour * 60 * pxPerMinute
                    drawRect(colors.separator, topLeft = Offset(0f, y), size = size.copy(height = line))
                }
            }
            .pointerInput(day.date) {
                detectTapGestures(
                    onTap = { actions.select(null); actions.focusDay(day.date) },
                    onDoubleTap = { offset ->
                        // Snap to the half hour above the pointer.
                        val minute = ((offset.y / pxPerMinute).toInt() / 30 * 30).coerceIn(0, MinutesPerDay - 30)
                        actions.startAt(day.date, LocalTime(minute / 60, minute % 60))
                    },
                )
            },
    ) {
        val columnWidth = maxWidth - Spacing.xs
        day.placed.forEach { p ->
            val o = p.occurrence
            val top = (p.startMinute * pxPerMinute).toDp()
            val height = (maxOf(p.endMinute - p.startMinute, MinLayoutMinutes) * pxPerMinute).toDp() - 1.dp
            val width = columnWidth / p.columns
            EventBlock(
                o,
                height = height,
                selected = selected == eventKey(o),
                conflict = o.key in content.conflicts,
                past = o.timingAt(state.now) == EventTiming.Past,
                modifier = Modifier
                    .offset(x = Stroke.hairline + width * p.column, y = top)
                    .size(width - 1.dp, height)
                    .clickable { actions.select(eventKey(o)) },
            )
        }
        if (day.isToday) {
            val y = (state.now.time.minutesOfDay() * pxPerMinute).toDp()
            Box(Modifier.offset(y = y - Stroke.focus / 2).fillMaxWidth().height(Stroke.focus).background(colors.accent))
            Box(Modifier.offset(x = -3.dp, y = y - 3.5.dp).size(7.dp).background(colors.accent, CircleShape))
        }
    }
}

@Composable
private fun Float.toDp() = with(LocalDensity.current) { this@toDp.toDp() }
