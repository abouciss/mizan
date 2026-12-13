package app.daybook.feature.today

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.Radius
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Stroke
import app.daybook.designsystem.Text
import app.daybook.designsystem.asFill
import app.daybook.designsystem.courseColor
import app.daybook.domain.DayProgress
import app.daybook.domain.formatTime
import app.daybook.domain.formatTimeRange
import app.daybook.domain.minutesOfDay
import app.daybook.domain.placeSideBySide
import kotlinx.datetime.LocalTime

/**
 * The right-hand column of Today in a wide window: the day as a timeline, then the
 * rest of the week's events. In a narrow window the same events stay in the list.
 */
@Composable
internal fun DayRail(agenda: DayAgenda?, week: List<TodayRow.Event>, now: kotlinx.datetime.LocalDateTime, modifier: Modifier) {
    Column(
        modifier
            .background(Daybook.colors.panel)
            .verticalScroll(rememberScrollState())
            .padding(start = Spacing.l, end = Spacing.l, top = Spacing.xl, bottom = Spacing.xl),
    ) {
        SectionHeader("Schedule", inset = false, modifier = Modifier.padding(bottom = Spacing.s))
        if (agenda == null) return@Column
        if (agenda.allDay.isNotEmpty()) {
            Text(
                "All day · " + agenda.allDay.joinToString(", "),
                Modifier.padding(start = Spacing.s, bottom = Spacing.s),
                style = Daybook.type.caption,
                color = Daybook.colors.textSecondary,
                maxLines = 2,
            )
        }
        if (agenda.items.isEmpty()) {
            Text(
                "Nothing scheduled today. Classes, planned study and timed deadlines are ruled in here.",
                Modifier.padding(horizontal = Spacing.s).padding(bottom = Spacing.s),
                style = Daybook.type.caption,
                color = Daybook.colors.textTertiary,
                maxLines = 2,
            )
        }
        // An empty day is still a ruled day with the present marked on it.
        DayTimeline(agenda, now.time.minutesOfDay())
        if (week.isNotEmpty()) {
            SectionHeader("Later this week", inset = false, modifier = Modifier.padding(top = Spacing.l))
            WeekList(week)
        }
    }
}

private val HourHeight = 40.dp
private val Gutter = 44.dp
/** Shortest height a block is drawn with, so it has room for its title. */
private const val MinBlockMinutes = 30

/**
 * Today from the first thing on it (08:00 at the latest) to the last (18:00 at the
 * earliest), to scale. Events are filled with their course's colour; planned study is
 * outlined in it over a lighter, translucent wash, since it is a suggestion rather than an appointment. Deadlines are
 * marks on the line at their time, and the current time is drawn across it in the accent.
 */
@Composable
private fun DayTimeline(agenda: DayAgenda, nowMinute: Int) {
    val colors = Daybook.colors
    val first = agenda.items.minOfOrNull { it.startMinute } ?: nowMinute
    val last = agenda.items.maxOfOrNull { maxOf(it.endMinute, it.startMinute + MinBlockMinutes) } ?: nowMinute
    val fromHour = minOf(8, first / 60, nowMinute / 60)
    val toHour = maxOf(18, (last + 59) / 60, nowMinute / 60 + 1).coerceAtMost(24)
    val minuteHeight = HourHeight / 60
    fun y(minute: Int): Dp = minuteHeight * (minute - fromHour * 60)

    Box(Modifier.fillMaxWidth().height(HourHeight * (toHour - fromHour) + Spacing.s)) {
        // Hour labels and lines.
        for (hour in fromHour..toHour) {
            val top = y(hour * 60)
            val nowNear = nowMinute in (hour * 60 - 12)..(hour * 60 + 12)
            if (hour < toHour && !nowNear) {
                Text(
                    formatTime(LocalTime(hour, 0)),
                    Modifier.offset(y = top - 7.dp),
                    style = Daybook.type.numeric,
                    color = colors.textTertiary,
                )
            }
            Box(Modifier.padding(start = Gutter).offset(y = top).fillMaxWidth().height(Stroke.hairline).background(colors.separator))
        }

        BoxWithConstraints(Modifier.padding(start = Gutter + Spacing.xs).fillMaxWidth()) {
            val laneWidth = maxWidth
            val blocks = agenda.items.filter { it.kind != AgendaKind.Deadline }
            placeSideBySide(blocks, start = { it.startMinute }, layoutEnd = { maxOf(it.endMinute, it.startMinute + MinBlockMinutes) }) { item, column, columns ->
                Triple(item, column, columns)
            }.forEach { (item, column, columns) ->
                val width = laneWidth / columns
                val height = minuteHeight * (maxOf(item.endMinute - item.startMinute, MinBlockMinutes)) - 2.dp
                TimelineBlock(
                    item,
                    height,
                    Modifier
                        .offset(x = width * column, y = y(item.startMinute) + 1.dp)
                        .width(width - 2.dp)
                        .height(height),
                )
            }
            agenda.items.filter { it.kind == AgendaKind.Deadline }.forEach { item ->
                DeadlineMark(item, Modifier.offset(y = y(item.startMinute) - 8.dp).fillMaxWidth())
            }
        }

        if (nowMinute in fromHour * 60..toHour * 60) {
            val top = y(nowMinute)
            Text(
                formatTime(LocalTime(nowMinute / 60, nowMinute % 60)),
                Modifier.offset(y = top - 7.dp),
                style = Daybook.type.numeric,
                color = colors.accent,
            )
            Box(Modifier.padding(start = Gutter - 3.dp).offset(y = top - 3.dp).size(7.dp).background(colors.accent, CircleShape))
            Box(Modifier.padding(start = Gutter).offset(y = top - 0.75.dp).fillMaxWidth().height(1.5.dp).background(colors.accent))
        }
    }
}

@Composable
private fun TimelineBlock(item: AgendaItem, height: Dp, modifier: Modifier) {
    val colors = Daybook.colors
    val course = courseColor(item.courseId)
    val tone = course ?: colors.textTertiary
    val study = item.kind == AgendaKind.Study
    val shape = RoundedCornerShape(Radius.small)
    Row(
        modifier
            .alpha(if (item.past) 0.55f else 1f)
            .then(
                // Planned study: a translucent wash of the course's colour inside its outline,
                // lighter than a class's fill since it is a suggestion, not an appointment.
                if (study) Modifier.background(tone.copy(alpha = if (colors.isDark) 0.22f else 0.16f), shape).border(Stroke.hairline, tone.copy(alpha = 0.7f), shape)
                else Modifier.background(course?.asFill(colors.isDark) ?: colors.selected, shape),
            )
            .drawBehind {
                // The course's colour as a bar down the left edge.
                drawRect(tone, size = size.copy(width = 2.dp.toPx()))
            }
            .padding(start = Spacing.s, end = Spacing.xs, top = 3.dp),
    ) {
        Column(Modifier.weight(1f)) {
            val time = formatTimeRange(LocalTime(item.startMinute / 60, item.startMinute % 60), LocalTime(item.endMinute / 60 % 24, item.endMinute % 60))
            val title = if (study) "Study · ${item.title}" else item.title
            Text(title, style = Daybook.type.caption, color = colors.textPrimary, maxLines = 1)
            if (height >= 34.dp) {
                Text(
                    listOfNotNull(time, item.detail).joinToString(" · "),
                    style = Daybook.type.caption,
                    color = colors.textSecondary,
                    maxLines = 1,
                )
            }
        }
        if (item.kind == AgendaKind.Exam) Text("Exam", style = Daybook.type.label, color = colors.textSecondary)
    }
}

/** A deadline at its time: a short tick on the line and its title, in red once it has passed undone. */
@Composable
private fun DeadlineMark(item: AgendaItem, modifier: Modifier) {
    val colors = Daybook.colors
    val color = if (item.past) colors.textTertiary else colors.danger
    Row(modifier.heightIn(min = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(10.dp).height(1.5.dp).background(color))
        Text(
            "Due ${formatTime(LocalTime(item.startMinute / 60, item.startMinute % 60))} · ${item.title}",
            Modifier.background(colors.panel).padding(horizontal = Spacing.xs),
            style = Daybook.type.caption,
            color = color,
            maxLines = 1,
        )
    }
}

/** The rest of the week's events, by day: time, course mark, title, place. */
@Composable
private fun WeekList(events: List<TodayRow.Event>) {
    val colors = Daybook.colors
    events.forEach { e ->
        if (e.dateLabel != null) {
            Text(
                e.dateLabel,
                Modifier.padding(start = Spacing.s, top = Spacing.s, bottom = Spacing.xxs),
                style = Daybook.type.bodyStrong,
                color = colors.textSecondary,
            )
        }
        Row(
            Modifier.fillMaxWidth().heightIn(min = 24.dp).padding(horizontal = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                e.occurrence.start?.time?.let(::formatTime) ?: "All day",
                Modifier.width(Gutter),
                style = Daybook.type.numeric,
                color = colors.textTertiary,
            )
            Box(Modifier.width(14.dp)) { CourseMark(e.occurrence.event.courseId) }
            Text(e.occurrence.title, Modifier.weight(1f), style = Daybook.type.caption, color = colors.textPrimary, maxLines = 1)
            if (e.isExam) {
                Text("Exam", Modifier.padding(start = Spacing.xs), style = Daybook.type.label, color = colors.textSecondary)
            } else {
                e.occurrence.location?.let {
                    Text(it, Modifier.padding(start = Spacing.xs), style = Daybook.type.caption, color = colors.textTertiary, maxLines = 1)
                }
            }
        }
    }
}

/**
 * "2 of 6 done" over one short segment per item, filled as they're done. Past a dozen
 * items the segments would be too small to count, so it becomes a single bar.
 */
@Composable
internal fun ProgressMeter(progress: DayProgress, modifier: Modifier = Modifier) {
    if (progress.total == 0) return
    val colors = Daybook.colors
    Column(modifier, horizontalAlignment = Alignment.End) {
        Text(
            if (progress.done == progress.total) "All ${progress.total} done" else "${progress.done} of ${progress.total} done",
            style = Daybook.type.numeric,
            color = colors.textSecondary,
        )
        Spacer(Modifier.height(Spacing.xs))
        if (progress.total <= 12) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                repeat(progress.total) { i ->
                    Box(Modifier.size(width = 12.dp, height = 3.dp).background(if (i < progress.done) colors.textPrimary else colors.border))
                }
            }
        } else {
            Box(Modifier.width(120.dp).height(3.dp).background(colors.border)) {
                Box(Modifier.fillMaxWidth(progress.done.toFloat() / progress.total).fillMaxHeight().background(colors.textPrimary))
            }
        }
    }
}
