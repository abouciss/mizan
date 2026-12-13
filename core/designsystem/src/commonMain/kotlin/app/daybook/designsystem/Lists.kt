package app.daybook.designsystem

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.ui.unit.dp

/**
 * Opens a context menu: a right-click with a mouse, or a long press with a finger, the
 * way touch screens ask for the same thing. A press that turns into a scroll is not one.
 */
fun Modifier.onSecondaryClick(onClick: (Offset) -> Unit): Modifier = pointerInput(onClick) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (currentEvent.buttons.isSecondaryPressed) {
            down.consume()
            onClick(down.position)
            return@awaitEachGesture
        }
        if (down.type != PointerType.Touch) return@awaitEachGesture
        var ended = false
        withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
            waitForUpOrCancellation()
            ended = true
        }
        if (!ended) {
            onClick(down.position)
            // The rest of this touch belongs to the menu, not to the row beneath it.
            do {
                val event = awaitPointerEvent()
                event.changes.forEach { it.consume() }
            } while (event.changes.any { it.pressed })
        }
    }
}

private val DoubleClickWindow = 400.milliseconds

/** Width reserved before a row's main content (checkbox column), so text aligns across rows and headers. */
val ListLeadingWidth = 28.dp

/**
 * The basic unit of every list in Daybook: an entry on a ruled line. Rows are divided
 * by hairline rules, never boxed.
 *
 * @param selected the row is the list's current selection: it sits on the deeper sheet
 * @param listFocused the containing list has keyboard focus; only then does the selection
 *   carry its vermilion rule, the way native lists show focus
 * @param ruled draw the hairline under the row; off where rows sit inside another structure
 */
@Composable
fun ListRow(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    listFocused: Boolean = false,
    onClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    onContextMenu: ((Offset) -> Unit)? = null,
    ruled: Boolean = true,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    content: @Composable RowScope.() -> Unit,
) {
    val colors = Daybook.colors
    var lastClick by remember { mutableStateOf<TimeMark?>(null) }
    val background = when {
        selected && listFocused -> colors.accentSubtle
        selected -> colors.selected
        else -> Color.Transparent
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Dimension.rowHeight)
            .background(background)
            .drawBehind {
                if (ruled) drawRect(colors.separator, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx()))
                if (selected && listFocused) drawRect(colors.accent, Offset.Zero, Size(Stroke.mark.toPx(), size.height))
            }
            .then(if (onContextMenu != null) Modifier.onSecondaryClick(onContextMenu) else Modifier)
            .then(
                if (onClick != null || onDoubleClick != null) {
                    // Not combinedClickable: it delays single clicks to wait for a second one,
                    // which makes selection feel slow. Single clicks act at once here.
                    Modifier.clickable {
                        val last = lastClick
                        lastClick = TimeSource.Monotonic.markNow()
                        onClick?.invoke()
                        if (onDoubleClick != null && last != null && last.elapsedNow() < DoubleClickWindow) {
                            lastClick = null
                            onDoubleClick()
                        }
                    }
                } else Modifier,
            )
            .padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Rows without a leading slot start at the edge; pass an empty one to keep the column.
        if (leading != null) Box(Modifier.width(ListLeadingWidth), contentAlignment = Alignment.CenterStart) { leading() }
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, content = content)
        if (trailing != null) {
            Row(
                Modifier.padding(start = Spacing.m),
                horizontalArrangement = Arrangement.spacedBy(Spacing.s),
                verticalAlignment = Alignment.CenterVertically,
                content = trailing,
            )
        }
    }
}

/**
 * A section of a page: a Mincho heading over a ruled line, with an optional [detail]
 * (a count or a duration) beside it and an optional section [number] before it.
 *
 * @param color the heading's ink; pass `danger` for a section that needs attention (Overdue)
 * @param inset line the heading up with the text of rows that have a checkbox column;
 *   off for lists whose rows have none
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    color: Color = Daybook.colors.textPrimary,
    inset: Boolean = true,
    /** A small mark before the heading, such as a course's colour. */
    leading: (@Composable () -> Unit)? = null,
    /** Section number, e.g. "03.2", set in the margin before the heading. */
    number: String? = null,
) {
    val colors = Daybook.colors
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = Spacing.l)
            .heightIn(min = Dimension.rowHeight)
            .drawBehind { drawRect(colors.textTertiary.copy(alpha = 0.55f), Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .padding(end = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(Spacing.s + if (inset) ListLeadingWidth else 0.dp), contentAlignment = Alignment.CenterStart) {
            if (number != null && inset) Text(number, style = Daybook.type.index, color = if (color == colors.textPrimary) colors.textTertiary else color)
        }
        if (number != null && !inset) Text(number, Modifier.padding(end = Spacing.s), style = Daybook.type.index, color = colors.textTertiary)
        if (leading != null) Box(Modifier.padding(end = 6.dp)) { leading() }
        Text(title, style = Daybook.type.heading, color = color)
        if (detail != null) {
            Text(
                detail,
                Modifier.padding(start = Spacing.s),
                style = Daybook.type.numeric,
                color = colors.textTertiary,
            )
        }
    }
}
