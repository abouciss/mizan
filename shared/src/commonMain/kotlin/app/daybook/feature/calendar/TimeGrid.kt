package app.daybook.feature.calendar

import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Spacer
import app.daybook.domain.DaysStep
import kotlin.math.roundToInt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ScrollState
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
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.Mizan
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
import androidx.compose.runtime.key
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.Dp
import app.daybook.designsystem.LocalDockClearance
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.rememberHaptics
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import app.daybook.designsystem.Radius

/*
 * Day and week views: an all-day strip (all-day events, then what's due) over a
 * scrolling 24-hour grid where timed events are laid out side by side when they
 * overlap. Double-clicking an empty slot starts a new event there.
 */

/** An hour of the grid: taller on a phone, so a class of an hour can be read and tapped. */
private val HourHeight: Dp
    @Composable @ReadOnlyComposable get() = if (LocalTouch.current) 64.dp else 44.dp
/** The hours' margin: wider on a phone, whose figures are larger. */
private val GutterWidth: Dp
    @Composable @ReadOnlyComposable get() = if (LocalTouch.current) 56.dp else 48.dp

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

/**
 * Days side by side, [perScreen] to the screen, as the iPhone calendar's multi-day view:
 * swiped sideways a day at a time (it settles on a whole day), the hours scrolled up and
 * down together. The first day shown is the anchor, so the arrows, Today and the title
 * follow the scroll, and the weeks either side are read as it nears them.
 */
@Composable
internal fun MultiDayGrid(content: CalendarContent, state: CalendarUiState, actions: CalendarActions, modifier: Modifier = Modifier, perScreen: Int = DaysStep) {
    val days = content.days
    val across = rememberScrollState()
    val density = LocalDensity.current
    val gutter = GutterWidth
    BoxWithConstraints(modifier) {
        val dayWidth = (maxWidth - gutter) / perScreen
        val dayPx = with(density) { dayWidth.toPx() }
        val currentDays by rememberUpdatedState(days)
        val anchor by rememberUpdatedState(state.anchor)
        fun indexOf(date: LocalDate) = currentDays.indexOfFirst { it.date == date }.coerceAtLeast(0)

        // Where the anchor's day starts, once the strip is laid out wide enough to reach it
        // (a new range is measured a frame after it arrives).
        suspend fun anchorOffset(): Int {
            val last = (currentDays.size - perScreen).coerceAtLeast(0)
            val target = (indexOf(anchor).coerceAtMost(last) * dayPx).roundToInt()
            snapshotFlow { across.maxValue }.first { it >= target }
            return target
        }
        // A new range read around the anchor: put the anchor back first, with no visible jump.
        LaunchedEffect(content.from, dayPx) {
            across.scrollTo(anchorOffset())
        }
        // The anchor moved by an arrow or Today: scroll there.
        LaunchedEffect(state.anchor) {
            if (across.isScrollInProgress) return@LaunchedEffect
            val target = anchorOffset()
            if (kotlin.math.abs(across.value - target) > 1) across.animateScrollTo(target)
        }
        // When a swipe ends, settle on a whole day and make it the anchor.
        LaunchedEffect(across, dayPx) {
            var wasMoving = false
            snapshotFlow { across.isScrollInProgress }.collect { moving ->
                // Only the end of a scroll counts, not the state it starts in.
                val ended = wasMoving && !moving
                wasMoving = moving
                if (!ended || dayPx <= 0f) return@collect
                val index = (across.value / dayPx).roundToInt().coerceIn(0, (currentDays.size - perScreen).coerceAtLeast(0))
                val target = (index * dayPx).roundToInt()
                if (across.value != target) across.animateScrollTo(target)
                currentDays.getOrNull(index)?.date?.let { if (it != anchor) actions.focusDay(it) }
            }
        }

        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth()) {
                Spacer(Modifier.width(gutter))
                Row(Modifier.weight(1f).horizontalScroll(across)) {
                    days.forEach { day -> DayHeader(day, focused = false, actions, Modifier.width(dayWidth), letter = false) }
                }
            }
            if (days.any { it.allDay.isNotEmpty() || it.deadlines.isNotEmpty() }) {
                Row(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
                    Box(Modifier.width(gutter)) {
                        Text("All day", Modifier.padding(top = 2.dp), style = Mizan.type.caption, color = Mizan.colors.textTertiary)
                    }
                    Row(Modifier.weight(1f).horizontalScroll(across)) {
                        days.forEach { day -> AllDayCell(day, state, actions, WeekStripLines, Modifier.width(dayWidth)) }
                    }
                }
            }
            Hairline()
            Hours(content, state, actions, Modifier.weight(1f), sideways = across to dayWidth)
        }
    }
}

@Composable
private fun DayHeader(day: CalendarDay, focused: Boolean, actions: CalendarActions, modifier: Modifier, letter: Boolean = true) {
    val colors = Mizan.colors
    if (LocalTouch.current) {
        // A phone's week is narrow: the weekday's letter over the date, today in sage.
        Column(
            modifier
                .clip(RoundedCornerShape(Radius.large))
                .clickable(role = Role.Button, onClickLabel = "Show this day") { actions.openDay(day.date) }
                .padding(vertical = Spacing.xs),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(formatWeekdayShort(day.date).let { if (letter) it.take(1) else it }, style = Mizan.type.caption, color = if (day.isToday) colors.accent else colors.textTertiary)
            Text(
                day.date.day.toString(),
                style = if (day.isToday || focused) Mizan.type.bodyStrong else Mizan.type.body,
                color = if (day.isToday) colors.accent else colors.textPrimary,
            )
        }
        return
    }
    Row(
        modifier
            .height(28.dp)
            .clickable(role = Role.Button, onClickLabel = "Show this day") { actions.openDay(day.date) }
            .padding(horizontal = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
    ) {
        Text(formatWeekdayShort(day.date), style = Mizan.type.caption, color = if (day.isToday) colors.accent else colors.textSecondary)
        Text(
            day.date.day.toString(),
            // Mono has one weight: the focused day stands out by ink, today by sage.
            style = Mizan.type.numeric,
            color = when {
                day.isToday -> colors.accent
                focused -> colors.textPrimary
                else -> colors.textSecondary
            },
        )
    }
}

/** All-day events and deadlines per day, above the hours. */
@Composable
private fun AllDayStrip(content: CalendarContent, state: CalendarUiState, actions: CalendarActions, maxLines: Int) {
    val anyItems = content.days.any { it.allDay.isNotEmpty() || it.deadlines.isNotEmpty() }
    Row(Modifier.fillMaxWidth().heightIn(min = if (anyItems) 0.dp else Spacing.s).padding(vertical = if (anyItems) Spacing.xs else 0.dp)) {
        Box(Modifier.width(GutterWidth)) {
            if (anyItems) Text("All day", Modifier.padding(top = 2.dp), style = Mizan.type.caption, color = Mizan.colors.textTertiary)
        }
        content.days.forEach { day -> AllDayCell(day, state, actions, maxLines, Modifier.weight(1f)) }
    }
}

/** One day's all-day events and deadlines, the rest collapsed into "+N more", which opens the day. */
@Composable
private fun AllDayCell(day: CalendarDay, state: CalendarUiState, actions: CalendarActions, maxLines: Int, modifier: Modifier) {
    val selected = state.position.selectedKey
    Column(modifier.padding(horizontal = Spacing.xxs)) {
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
                style = Mizan.type.caption,
                color = Mizan.colors.textSecondary,
            )
        }
    }
}

/**
 * The scrolling 24-hour grid. Opens at the period's first event or 08:00, whichever is
 * earlier, moved down only as far as needed to show the current time when today is in view.
 */
@Composable
private fun Hours(
    content: CalendarContent,
    state: CalendarUiState,
    actions: CalendarActions,
    modifier: Modifier,
    /** For days side by side that scroll sideways: the shared sideways scroll and a day's width. */
    sideways: Pair<ScrollState, Dp>? = null,
) {
    val colors = Mizan.colors
    val scroll = rememberScrollState()
    val density = LocalDensity.current
    val hourHeight = HourHeight
    val pxPerMinute = with(density) { hourHeight.toPx() } / 60f

    // Scrolled to the morning when a period opens; days scrolled sideways keep their hour.
    val opened: Any = if (sideways != null) state.view else content.from to content.to
    LaunchedEffect(opened, scroll.viewportSize) {
        if (scroll.viewportSize == 0) return@LaunchedEffect
        val visibleMinutes = (scroll.viewportSize / pxPerMinute).toInt()
        val earliest = content.days.flatMap { it.placed }.minOfOrNull { it.startMinute }
        var target = minOf(earliest ?: (8 * 60), 8 * 60) - 30
        if (content.days.any { it.isToday }) target = maxOf(target, state.now.time.minutesOfDay() + 60 - visibleMinutes)
        scroll.scrollTo((target.coerceAtLeast(0) * pxPerMinute).toInt())
    }

    // On a phone the last hours scroll clear of the dock.
    Box(modifier.fillMaxWidth().verticalScroll(scroll).padding(bottom = LocalDockClearance.current)) {
        Row(Modifier.fillMaxWidth().height(hourHeight * 24)) {
            Box(Modifier.width(GutterWidth).fillMaxHeight()) {
                val nowMinute = state.now.time.minutesOfDay()
                val showsNow = content.days.any { it.isToday }
                for (hour in 1 until 24) {
                    // The current time takes the place of an hour label it would collide with.
                    if (showsNow && kotlin.math.abs(nowMinute - hour * 60) < 20) continue
                    Text(
                        formatTime(LocalTime(hour, 0)),
                        Modifier.offset(y = hourHeight * hour - 8.dp).padding(end = Spacing.s),
                        style = Mizan.type.numeric,
                        color = colors.textTertiary,
                    )
                }
            }
            if (sideways != null) {
                val (across, dayWidth) = sideways
                Box(Modifier.weight(1f).fillMaxHeight().horizontalScroll(across)) {
                    Row(Modifier.fillMaxHeight()) {
                        content.days.forEach { day ->
                            DayColumn(day, content, state, actions, pxPerMinute, Modifier.width(dayWidth).fillMaxHeight())
                        }
                    }
                }
            } else {
                content.days.forEach { day ->
                    DayColumn(day, content, state, actions, pxPerMinute, Modifier.weight(1f).fillMaxHeight())
                }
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
    val colors = Mizan.colors
    val y = (minute * pxPerMinute).toDp()
    Text(
        formatTime(LocalTime(minute / 60, minute % 60)),
        Modifier.offset(y = y - 8.dp).width(GutterWidth).padding(end = Spacing.s),
        style = Mizan.type.numeric,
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
    val colors = Mizan.colors
    val selected = state.position.selectedKey
    val touch = LocalTouch.current
    val haptics = rememberHaptics()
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
                // Snap to the half hour above the pointer.
                fun slot(offset: Offset) = ((offset.y / pxPerMinute).toInt() / 30 * 30).coerceIn(0, MinutesPerDay - 30)
                    .let { LocalTime(it / 60, it % 60) }
                detectTapGestures(
                    onTap = { actions.select(null); actions.focusDay(day.date) },
                    // A pointer double-clicks an empty slot; a finger holds it.
                    onDoubleTap = if (touch) null else { offset -> actions.startAt(day.date, slot(offset)) },
                    onLongPress = if (touch) { offset -> haptics.hold(); actions.startAt(day.date, slot(offset)) } else null,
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
