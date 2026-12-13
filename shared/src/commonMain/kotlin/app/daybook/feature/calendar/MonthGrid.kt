package app.daybook.feature.calendar

import androidx.compose.foundation.background
import app.daybook.domain.EventTiming
import app.daybook.domain.timingAt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Stroke
import app.daybook.designsystem.Text
import app.daybook.domain.formatMonthCellDay
import app.daybook.domain.formatWeekdayShort
import app.daybook.domain.model.EventOccurrence

/*
 * Month view: whole weeks, Monday first. Each day lists as many of its items as fit,
 * in agenda order (all-day events, timed events, then what's due), and collapses the
 * rest into "+N more", which opens the day.
 */

private val DayNumberHeight = 22.dp

@Composable
internal fun MonthGrid(content: CalendarContent, state: CalendarUiState, actions: CalendarActions, modifier: Modifier = Modifier) {
    val colors = Daybook.colors
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            content.days.take(7).forEach { day ->
                Text(
                    formatWeekdayShort(day.date),
                    Modifier.weight(1f).padding(horizontal = Spacing.xs, vertical = Spacing.xs),
                    style = Daybook.type.caption,
                    color = colors.textTertiary,
                )
            }
        }
        content.days.chunked(7).forEach { week ->
            Row(Modifier.fillMaxWidth().weight(1f)) {
                week.forEach { day -> MonthCell(day, content, state, actions, Modifier.weight(1f).fillMaxHeight()) }
            }
        }
    }
}

private sealed interface CellItem {
    data class Event(val occurrence: EventOccurrence) : CellItem
    data class Due(val item: DeadlineItem) : CellItem
}

@Composable
private fun MonthCell(day: CalendarDay, content: CalendarContent, state: CalendarUiState, actions: CalendarActions, modifier: Modifier) {
    val colors = Daybook.colors
    val selected = state.position.selectedKey
    val focused = state.anchor == day.date
    BoxWithConstraints(
        modifier
            .background(if (focused) colors.hover else colors.background)
            .drawBehind {
                val line = Stroke.hairline.toPx()
                drawRect(colors.separator, size = size.copy(height = line))
                drawRect(colors.separator, topLeft = Offset(0f, 0f), size = size.copy(width = line))
            }
            .pointerInput(day.date) {
                detectTapGestures(
                    onTap = { actions.select(null); actions.focusDay(day.date) },
                    onDoubleTap = { actions.startAt(day.date, null) },
                )
            }
            .padding(Spacing.xxs),
    ) {
        val items: List<CellItem> =
            day.allDay.map { CellItem.Event(it) } + day.timed.filter { it.date == day.date }.map { CellItem.Event(it) } + day.deadlines.map { CellItem.Due(it) }
        val capacity = ((maxHeight - DayNumberHeight) / LineHeight).toInt().coerceAtLeast(0)
        val room = if (items.size > capacity) (capacity - 1).coerceAtLeast(0) else items.size
        Column {
            Text(
                formatMonthCellDay(day.date),
                Modifier
                    .height(DayNumberHeight)
                    .clickable(role = Role.Button, onClickLabel = "Show this day") { actions.openDay(day.date) }
                    .padding(horizontal = Spacing.xs, vertical = 3.dp),
                style = Daybook.type.numeric.copy(fontWeight = if (day.isToday) FontWeight.SemiBold else FontWeight.Normal),
                color = when {
                    day.isToday -> colors.accent
                    day.inPeriod -> colors.textPrimary
                    else -> colors.textTertiary
                },
            )
            items.take(room).forEach { item ->
                when (item) {
                    is CellItem.Event -> EventLine(
                        item.occurrence,
                        selected = selected == eventKey(item.occurrence),
                        conflict = item.occurrence.key in content.conflicts,
                        past = item.occurrence.timingAt(state.now) == EventTiming.Past,
                        modifier = Modifier.clickable { actions.select(eventKey(item.occurrence)) },
                    )
                    is CellItem.Due -> DeadlineLine(item.item, selected == item.item.key, Modifier.clickable { actions.select(item.item.key) })
                }
            }
            if (items.size > room) {
                Box(Modifier.height(LineHeight).clickable { actions.openDay(day.date) }.padding(horizontal = Spacing.xs)) {
                    Text("+${items.size - room} more", style = Daybook.type.caption, color = colors.textSecondary)
                }
            }
        }
    }
}
