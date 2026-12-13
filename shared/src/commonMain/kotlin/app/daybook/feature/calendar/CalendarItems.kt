package app.daybook.feature.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.asFill
import app.daybook.designsystem.courseColor
import app.daybook.designsystem.Glyph
import app.daybook.designsystem.GlyphIcon
import app.daybook.designsystem.Radius
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Stroke
import app.daybook.designsystem.Text
import app.daybook.domain.model.EventKind
import app.daybook.domain.model.EventOccurrence

/*
 * How calendar items look. Hue says which course an item belongs to (muted, from the
 * course palette; neutral for no course). Kinds are told apart by shape and weight:
 *
 * - Class: a block filled with a faint wash of its course colour, the colour itself as a bar.
 * - Appointment: an outlined block, no fill.
 * - Exam: a filled block with a strong bar, a bold title and the word "Exam".
 * - Deadlines (tasks and assignments) are never blocks: a small checkbox square and a line.
 *
 * The accent marks only selection, today and the current time; danger marks only
 * overlaps and overdue work.
 */

private val Shape = RoundedCornerShape(Radius.small)
internal val LineHeight = 18.dp

/** Fill, outline and leading bar for an event of [kind]. */
private data class KindLook(val fill: Color, val outline: Color?, val bar: Color?, val strong: Boolean)

@Composable
private fun look(occurrence: EventOccurrence): KindLook {
    val colors = Daybook.colors
    val course = courseColor(occurrence.event.courseId)
    val wash = course?.asFill(colors.isDark) ?: colors.selected
    return when (occurrence.kind) {
        EventKind.Class -> KindLook(wash, null, course ?: colors.textTertiary, strong = false)
        EventKind.Appointment -> KindLook(colors.background, course?.copy(alpha = 0.6f) ?: colors.border, null, strong = false)
        EventKind.Exam -> KindLook(wash, null, colors.textPrimary, strong = true)
    }
}

/**
 * An event in the time grid. Tall enough, it shows its time and place under the title;
 * otherwise "09:00 Title" on one line. Overlapping another event, its time turns danger.
 */
@Composable
internal fun EventBlock(
    occurrence: EventOccurrence,
    height: Dp,
    selected: Boolean,
    conflict: Boolean,
    past: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = Daybook.colors
    val look = look(occurrence)
    val time = formatOccurrenceTime(occurrence)
    val timeColor = if (conflict) colors.danger else colors.textSecondary
    val titleStyle = Daybook.type.caption.copy(fontWeight = if (look.strong) FontWeight.SemiBold else FontWeight.Medium)
    Box(
        modifier
            .clip(Shape)
            .background(look.fill, Shape)
            .then(
                when {
                    selected -> Modifier.border(Stroke.focus, colors.accent, Shape)
                    look.outline != null -> Modifier.border(Stroke.hairline, look.outline, Shape)
                    else -> Modifier
                },
            )
            .alpha(if (past && !selected) 0.55f else 1f),
    ) {
        Row(Modifier.fillMaxHeight()) {
            look.bar?.let { Box(Modifier.width(3.dp).fillMaxHeight().background(it)) }
            Column(Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xxs)) {
                if (height < 34.dp) {
                    Row {
                        Text(time.substringBefore('–'), Modifier.padding(end = Spacing.xs), style = Daybook.type.numeric, color = timeColor)
                        Text(occurrence.title, style = titleStyle, color = colors.textPrimary)
                    }
                } else {
                    val lines = ((height - 20.dp) / 16.dp).toInt().coerceAtLeast(1)
                    Text(occurrence.title, style = titleStyle, color = colors.textPrimary, maxLines = if (lines >= 3) 2 else 1)
                    val details = listOfNotNull(
                        "Exam".takeIf { occurrence.kind == EventKind.Exam },
                        time,
                    ).joinToString(" · ")
                    Text(details, style = Daybook.type.numeric, color = timeColor)
                    if (lines >= 3) occurrence.location?.let { Text(it, style = Daybook.type.caption, color = colors.textSecondary) }
                }
            }
        }
    }
}

/** Kind and course as a small mark for compact lines (month cells, the all-day strip). */
@Composable
internal fun KindMark(occurrence: EventOccurrence, modifier: Modifier = Modifier) {
    val colors = Daybook.colors
    val tone = courseColor(occurrence.event.courseId) ?: colors.textTertiary
    val shape = RoundedCornerShape(1.dp)
    val base = modifier.width(3.dp).height(12.dp)
    when (occurrence.kind) {
        EventKind.Class -> Box(base.background(tone, shape))
        EventKind.Appointment -> Box(base.border(Stroke.hairline, tone, shape))
        EventKind.Exam -> Box(base.background(colors.textPrimary, shape))
    }
}

/** One line for an event in a month cell or the all-day strip: mark, time (if timed), title. */
@Composable
internal fun EventLine(occurrence: EventOccurrence, selected: Boolean, conflict: Boolean, past: Boolean, modifier: Modifier = Modifier) {
    val colors = Daybook.colors
    val strong = occurrence.kind == EventKind.Exam
    Row(
        modifier
            .fillMaxWidth()
            .height(LineHeight)
            .clip(Shape)
            .background(if (selected) colors.accentSubtle else Color.Transparent)
            .padding(horizontal = Spacing.xxs)
            .alpha(if (past && !selected) 0.55f else 1f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KindMark(occurrence, Modifier.padding(end = Spacing.xs))
        occurrence.start?.let {
            Text(app.daybook.domain.formatTime(it.time), Modifier.padding(end = Spacing.xs), style = Daybook.type.numeric, color = if (conflict) colors.danger else colors.textSecondary)
        }
        Text(
            occurrence.title,
            style = Daybook.type.caption.copy(fontWeight = if (strong) FontWeight.SemiBold else FontWeight.Normal),
            color = colors.textPrimary,
        )
    }
}

/** A task or assignment due on a day: an unticked (or ticked) square, the time if any, the title. */
@Composable
internal fun DeadlineLine(item: DeadlineItem, selected: Boolean, modifier: Modifier = Modifier) {
    val colors = Daybook.colors
    val done = item.deadline.isDone
    Row(
        modifier
            .fillMaxWidth()
            .height(LineHeight)
            .clip(Shape)
            .background(if (selected) colors.accentSubtle else Color.Transparent)
            .padding(horizontal = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The same open circle as a task row's checkbox, small enough for a calendar line.
        Box(
            Modifier
                .padding(end = Spacing.xs)
                .size(10.dp)
                .background(if (done) colors.textTertiary else Color.Transparent, CircleShape)
                .border(Stroke.hairline, if (done) colors.textTertiary else if (item.overdue) colors.danger else colors.textSecondary, CircleShape),
        )
        item.time?.let {
            Text(it, Modifier.padding(end = Spacing.xs), style = Daybook.type.numeric, color = if (item.overdue) colors.danger else colors.textSecondary)
        }
        Text(
            item.deadline.title,
            style = if (done) Daybook.type.caption.copy(textDecoration = TextDecoration.LineThrough) else Daybook.type.caption,
            color = if (done) colors.textTertiary else colors.textPrimary,
        )
    }
}
