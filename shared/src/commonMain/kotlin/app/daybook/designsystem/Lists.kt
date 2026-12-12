package app.daybook.designsystem

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Calls [onClick] with the pointer position on a secondary (right) click. */
fun Modifier.onSecondaryClick(onClick: (Offset) -> Unit): Modifier = pointerInput(onClick) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed) {
                val change = event.changes.first()
                change.consume()
                onClick(change.position)
            }
        }
    }
}

private val DoubleClickWindow = 400.milliseconds

/** Width reserved before a row's main content (checkbox column), so text aligns across rows and headers. */
val ListLeadingWidth = 28.dp

/**
 * The basic unit of every list in Daybook. Rows are separated by space and
 * alignment, not boxes.
 *
 * @param selected the row is the list's current selection
 * @param listFocused the containing list has keyboard focus; selection is shown in
 *   the accent tint only then, the way native lists do
 */
@Composable
fun ListRow(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    listFocused: Boolean = false,
    onClick: (() -> Unit)? = null,
    onDoubleClick: (() -> Unit)? = null,
    onContextMenu: ((Offset) -> Unit)? = null,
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
            .background(background, RoundedCornerShape(Radius.small))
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
        Box(Modifier.width(ListLeadingWidth), contentAlignment = Alignment.CenterStart) { leading?.invoke() }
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
 * Upper-case group label with an optional count. When [expanded] is non-null the
 * header toggles its group open and closed.
 */
@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    count: Int? = null,
    color: Color = Daybook.colors.textTertiary,
    expanded: Boolean? = null,
    onToggle: (() -> Unit)? = null,
) {
    val rotation by animateFloatAsState(if (expanded == true) 90f else 0f, tween(Motion.standard))
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Dimension.rowHeight)
            .then(
                if (onToggle != null) Modifier.clickable(role = Role.Button, onClick = onToggle) else Modifier,
            )
            .padding(start = Spacing.s, end = Spacing.s, top = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(ListLeadingWidth), contentAlignment = Alignment.CenterStart) {
            if (expanded != null) GlyphIcon(Glyph.ChevronRight, color, Modifier.rotate(rotation))
        }
        Text(title.uppercase(), style = Daybook.type.label, color = color)
        if (count != null) {
            Text(
                count.toString(),
                Modifier.padding(start = Spacing.s),
                style = Daybook.type.numeric,
                color = Daybook.colors.textTertiary,
            )
        }
    }
}
