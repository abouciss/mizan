package app.daybook.designsystem

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.Dp
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
val ListLeadingWidth: Dp
    @Composable @ReadOnlyComposable get() = if (LocalTouch.current) 40.dp else 28.dp

/**
 * The basic unit of every list in Daybook: an entry on a ruled line. Rows are divided
 * by hairline rules, never boxed.
 *
 * @param selected the row is the list's current selection: it sits on the deeper sheet
 * @param listFocused the containing list has keyboard focus; only then does the selection
 *   carry its sage mark, the way native lists show focus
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
    val colors = Mizan.colors
    val touch = LocalTouch.current
    var lastClick by remember { mutableStateOf<TimeMark?>(null) }
    val background = when {
        selected && (listFocused || touch) -> colors.accentSubtle
        selected -> colors.selected
        else -> Color.Transparent
    }
    // On a phone a row lies inside a card: its rule starts under its text, as iOS insets a
    // grouped list's separators, and the card's own edges end the group.
    val ruleStart = if (touch) Spacing.l + (if (leading != null) ListLeadingWidth else 0.dp) else 0.dp
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (touch) Dimension.touchRowHeight + Spacing.s else Dimension.rowHeight)
            .background(background)
            .drawBehind {
                if (ruled) {
                    val start = ruleStart.toPx()
                    drawRect(colors.separator, Offset(start, size.height - 1.dp.toPx()), Size(size.width - start, 1.dp.toPx()))
                }
                // A short sage mark in the margin, the way a reader marks a line.
                if (selected && listFocused && !touch) drawRect(colors.accent, Offset(0f, size.height * 0.2f), Size(Stroke.mark.toPx(), size.height * 0.6f))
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
            .padding(horizontal = if (touch) Spacing.l else Spacing.s, vertical = if (touch) Spacing.xxs else 0.dp),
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
 * A section of a page: a Garamond heading over a fine rule, with an optional [detail]
 * (a count or a duration) beside it in mono.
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
    color: Color = Mizan.colors.textPrimary,
    inset: Boolean = true,
    /** A small mark before the heading, such as a course's colour. */
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = Mizan.colors
    if (LocalTouch.current) {
        // On a phone the heading stands over its group, no rule: the card below divides.
        Row(
            modifier.fillMaxWidth().padding(start = Spacing.xs, end = Spacing.xs, top = Spacing.xl, bottom = Spacing.s),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (leading != null) Box(Modifier.padding(end = Spacing.s, bottom = 8.dp)) { leading() }
            Text(title, Modifier.weight(1f, fill = false), style = Mizan.type.heading, color = color)
            if (detail != null) {
                Text(detail, Modifier.padding(start = Spacing.s, bottom = 4.dp), style = Mizan.type.numeric, color = colors.textTertiary)
            }
        }
        return
    }
    Row(
        modifier
            .fillMaxWidth()
            .padding(top = Spacing.xl)
            .heightIn(min = Dimension.rowHeight)
            .drawBehind { drawRect(colors.rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }
            .padding(end = Spacing.s, bottom = Spacing.xxs),
        verticalAlignment = Alignment.Bottom,
    ) {
        Spacer(Modifier.width(Spacing.s + if (inset) ListLeadingWidth else 0.dp))
        if (leading != null) Box(Modifier.padding(end = 6.dp, bottom = 7.dp)) { leading() }
        Text(title, style = Mizan.type.heading, color = color)
        if (detail != null) {
            Text(
                detail,
                Modifier.padding(start = Spacing.s, bottom = 4.dp),
                style = Mizan.type.numeric,
                color = colors.textTertiary,
            )
        }
    }
}

/** Where a row falls in its group: its card rounds the corners at the group's ends. */
enum class GroupPosition { Only, First, Middle, Last;
    val isLast: Boolean get() = this == Only || this == Last

    companion object {
        fun of(index: Int, size: Int): GroupPosition = when {
            size <= 1 -> Only
            index == 0 -> First
            index == size - 1 -> Last
            else -> Middle
        }
    }
}

/**
 * One cell of a grouped card on a phone, for lists whose rows are separate lazy items:
 * the card's paper behind the row, with its corners rounded only where the group starts
 * and ends, so consecutive cells read as one card.
 */
fun Modifier.groupCell(position: GroupPosition, colors: MizanColors): Modifier {
    val r = Radius.large
    val shape = when (position) {
        GroupPosition.Only -> RoundedCornerShape(r)
        GroupPosition.First -> RoundedCornerShape(topStart = r, topEnd = r)
        GroupPosition.Middle -> RoundedCornerShape(0.dp)
        GroupPosition.Last -> RoundedCornerShape(bottomStart = r, bottomEnd = r)
    }
    return clip(shape).background(colors.card)
}

/**
 * A card of paper on a phone's page, for a group that is laid out at once (a course's
 * schedule, a sheet's fields). Rows inside keep their own inset rules.
 */
@Composable
fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.large))
            .background(Mizan.colors.card),
        content = content,
    )
}
