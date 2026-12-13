package app.daybook.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.AsyncContent
import app.daybook.designsystem.CourseMark
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.EmptyState
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Stroke
import app.daybook.designsystem.Text
import app.daybook.designsystem.courseColor
import app.daybook.domain.ConsistencyDays
import app.daybook.domain.Insights
import app.daybook.domain.formatDuration
import app.daybook.domain.formatPercent
import app.daybook.domain.isoWeekNumber
import app.daybook.domain.weekStartOf
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus
import org.koin.compose.viewmodel.koinViewModel

/*
 * Insights, set like a ledger's summary page: figures first, then the weeks, the
 * courses, the days. Ink for what happened, the accent only for this week and today.
 */

@Composable
internal fun InsightsPage(viewModel: InsightsViewModel = koinViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AsyncContent(state, onRetry = viewModel::retry) { content ->
        val insights = content.insights
        if (!insights.hasStudy && insights.completedPerWeek.all { it.count == 0 }) {
            EmptyState("Insights fill in as you log study from the Plan and complete tasks: hours per week, time per course and how regularly you work.")
            return@AsyncContent
        }
        Column {
            KeyFigures(insights)
            SectionHeader("Study hours per week", detail = "last $InsightWeeks weeks", inset = false, modifier = Modifier.padding(top = Spacing.l))
            WeekBars(
                values = insights.weeks.map { it.minutes },
                labels = insights.weeks.map { "W${isoWeekNumber(it.weekStart)}" },
                figure = { if (it > 0) formatHours(it) else "" },
            )
            SectionHeader("Time per course", detail = formatDuration(insights.totalMinutes), inset = false, modifier = Modifier.padding(top = Spacing.l))
            CourseTimes(insights, content.courseNames)
            SectionHeader("Consistency", detail = "last $ConsistencyDays days", inset = false, modifier = Modifier.padding(top = Spacing.l))
            ConsistencyGrid(insights, content.today)
            SectionHeader("Tasks completed per week", inset = false, modifier = Modifier.padding(top = Spacing.l))
            WeekBars(
                values = insights.completedPerWeek.map { it.count },
                labels = insights.completedPerWeek.map { "W${isoWeekNumber(it.weekStart)}" },
                figure = { if (it > 0) it.toString() else "" },
            )
        }
    }
}

/** "3.5h": hours for chart labels, where "3h 30m" is too wide. */
private fun formatHours(minutes: Int): String {
    val tenths = (minutes + 3) / 6
    return if (tenths % 10 == 0) "${tenths / 10}h" else "${tenths / 10}.${tenths % 10}h"
}

/** Time first, then regularity; the figures wrap onto more lines where the page is narrow. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KeyFigures(insights: Insights) {
    val thisWeek = insights.weeks.lastOrNull()?.minutes ?: 0
    FlowRow(
        Modifier.padding(horizontal = Spacing.s, vertical = Spacing.s),
        horizontalArrangement = Arrangement.spacedBy(Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.m),
        maxItemsInEachRow = 4,
    ) {
        Figure("This week", formatDuration(thisWeek))
        Figure("Weekly average", formatDuration(insights.weeklyAverageMinutes))
        Figure("Per study day", insights.minutesPerStudyDay?.let(::formatDuration) ?: "—")
        Figure("Done on time", insights.onTimeRate?.let { formatPercent(it * 100) } ?: "—")
        Figure("Current streak", days(insights.currentStreak), accent = insights.currentStreak > 0)
        Figure("Longest streak", days(insights.longestStreak))
        Figure("Days studied", "${insights.daysStudied} of $ConsistencyDays")
    }
}

private fun days(n: Int) = if (n == 1) "1 day" else "$n days"

@Composable
private fun Figure(label: String, value: String, accent: Boolean = false) {
    Column(Modifier.widthIn(min = 96.dp)) {
        Text(label.uppercase(), style = Daybook.type.label, color = Daybook.colors.textTertiary)
        Text(value, Modifier.padding(top = Spacing.xxs), style = Daybook.type.heading, color = if (accent) Daybook.colors.accent else Daybook.colors.textPrimary)
    }
}

/** A bar per week, the current one last and in full ink, its figure above it. */
@Composable
private fun WeekBars(values: List<Int>, labels: List<String>, figure: (Int) -> String) {
    val colors = Daybook.colors
    val max = values.maxOrNull()?.coerceAtLeast(1) ?: 1
    val height = 88.dp
    // Bars narrow to fit a phone; on a wide page they keep their width.
    BoxWithConstraints(Modifier.padding(horizontal = Spacing.s, vertical = Spacing.s)) {
    val barWidth = ((maxWidth - 6.dp * (values.size - 1)) / values.size.coerceAtLeast(1)).coerceIn(14.dp, BarWidth)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { i, value ->
            val current = i == values.lastIndex
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (barWidth < 26.dp) figure(value).removeSuffix("h") else figure(value), style = Daybook.type.numeric, color = if (current) colors.textPrimary else colors.textTertiary, maxLines = 1)
                Box(Modifier.width(barWidth).height(height), contentAlignment = Alignment.BottomCenter) {
                    if (value > 0) {
                        Box(
                            Modifier
                                .width(barWidth)
                                .height((height * (value.toFloat() / max)).coerceAtLeast(2.dp))
                                .background(if (current) colors.textPrimary else colors.textTertiary.copy(alpha = 0.6f)),
                        )
                    } else {
                        Box(Modifier.width(barWidth).height(1.dp).background(colors.border))
                    }
                }
                Text(
                    if (barWidth < 26.dp) labels[i].removePrefix("W") else labels[i],
                    Modifier.padding(top = Spacing.xxs),
                    style = Daybook.type.numeric,
                    color = if (current) colors.accent else colors.textTertiary,
                )
            }
        }
    }
    }
}

private val BarWidth = 30.dp

/** Each course's share of the study, longest first, as a ruled bar in its colour. */
@Composable
private fun CourseTimes(insights: Insights, names: Map<String, String>) {
    val colors = Daybook.colors
    val total = insights.byCourse.sumOf { it.minutes }.coerceAtLeast(1)
    val longest = insights.byCourse.maxOfOrNull { it.minutes }?.coerceAtLeast(1) ?: 1
    if (insights.byCourse.isEmpty()) {
        Text("No study logged in these weeks.", Modifier.padding(Spacing.s), style = Daybook.type.caption, color = colors.textTertiary)
        return
    }
    insights.byCourse.forEach { entry ->
        Row(
            Modifier.fillMaxWidth().heightIn(min = 30.dp).padding(horizontal = Spacing.s),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.width(14.dp)) { CourseMark(entry.courseId) }
            Text(entry.courseId?.let(names::get) ?: "No course", Modifier.fillMaxWidth(0.4f).widthIn(max = 200.dp))
            Box(Modifier.weight(1f).height(8.dp)) {
                Box(
                    Modifier
                        .fillMaxWidth(entry.minutes.toFloat() / longest)
                        .fillMaxHeight()
                        .background(courseColor(entry.courseId) ?: colors.textTertiary),
                )
            }
            Text(formatDuration(entry.minutes), Modifier.width(72.dp), style = Daybook.type.numeric.copy(textAlign = TextAlign.End), color = colors.textPrimary)
            Text(
                "${(entry.minutes * 100 + total / 2) / total}%",
                Modifier.width(48.dp),
                style = Daybook.type.numeric.copy(textAlign = TextAlign.End),
                color = colors.textTertiary,
            )
        }
    }
}

/**
 * The last four weeks as a calendar of squares, a row per week from Monday: empty for no
 * study, inked deeper the longer you studied. Today is ringed in the accent.
 */
@Composable
private fun ConsistencyGrid(insights: Insights, today: LocalDate) {
    val colors = Daybook.colors
    val first = today.minus(DatePeriod(days = ConsistencyDays - 1))
    val minutesOn = { date: LocalDate ->
        val index = (date.toEpochDays() - first.toEpochDays()).toInt()
        insights.days.getOrNull(index)
    }
    val cell = 20.dp
    Row(Modifier.padding(horizontal = Spacing.s, vertical = Spacing.s), verticalAlignment = Alignment.Top) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.padding(start = 40.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                    Text(it, Modifier.width(cell), style = Daybook.type.numeric.copy(textAlign = TextAlign.Center), color = colors.textTertiary)
                }
            }
            var week = weekStartOf(first)
            while (week <= today) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("W${isoWeekNumber(week)}", Modifier.width(36.dp), style = Daybook.type.numeric, color = colors.textTertiary)
                    for (d in 0 until 7) {
                        val date = week.plus(DatePeriod(days = d))
                        DayCell(minutesOn(date), date == today, cell)
                    }
                }
                week = week.plus(DatePeriod(days = 7))
            }
        }
        Spacer(Modifier.width(Spacing.xl))
        Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(top = 22.dp)) {
            LegendRow(0, "None")
            LegendRow(30, "Under 1h")
            LegendRow(90, "1–2h")
            LegendRow(150, "2h or more")
        }
    }
}

/** Ink for a day's study: none, light, medium, full. */
@Composable
private fun inkFor(minutes: Int): Color? {
    val colors = Daybook.colors
    return when {
        minutes <= 0 -> null
        minutes < 60 -> colors.textTertiary.copy(alpha = 0.45f)
        minutes < 120 -> colors.textSecondary
        else -> colors.textPrimary
    }
}

@Composable
private fun DayCell(minutes: Int?, isToday: Boolean, size: Dp) {
    val colors = Daybook.colors
    if (minutes == null) {
        Spacer(Modifier.size(size))
        return
    }
    val ink = inkFor(minutes)
    Box(
        Modifier
            .size(size)
            .then(if (ink != null) Modifier.background(ink) else Modifier.border(Stroke.hairline, colors.separator))
            .then(if (isToday) Modifier.border(Stroke.mark, colors.accent) else Modifier),
    )
}

@Composable
private fun LegendRow(minutes: Int, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        DayCell(minutes, isToday = false, size = 12.dp)
        Text(label, Modifier.padding(start = Spacing.xs), style = Daybook.type.caption, color = Daybook.colors.textTertiary)
    }
}
