package app.daybook.designsystem

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role

/**
 * A destination in the desktop's navigation column. The open one sits on a faint sage
 * sheet with a short sage mark in the margin; the keyboard shortcut appears on hover, so
 * it can be found without adding noise.
 */
@Composable
fun SidebarItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shortcut: Shortcut? = null,
) {
    val colors = Mizan.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Dimension.rowHeight + Spacing.xs)
            .background(if (selected) colors.accentSubtle else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(Radius.small))
            .drawBehind {
                if (selected) drawRect(colors.accent, Offset(0f, size.height * 0.25f), Size(Stroke.mark.toPx(), size.height * 0.5f))
            }
            .selectable(selected, interactionSource = source, indication = LocalIndication.current, role = Role.Tab, onClick = onClick)
            .padding(horizontal = Spacing.m),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            Modifier.weight(1f),
            style = if (selected) Mizan.type.bodyStrong else Mizan.type.body,
            color = if (selected || hovered) colors.textPrimary else colors.textSecondary,
        )
        if (shortcut != null && hovered) ShortcutHint(shortcut)
    }
}

/**
 * One tab of a vertical tab list, like an entry in a book's index: the name, and on the
 * right a count in mono. The open tab sits on a faint sage sheet with a sage mark.
 */
@Composable
fun VerticalTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = Mizan.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = if (LocalTouch.current) Dimension.touchRowHeight else Dimension.rowHeight)
            .background(if (selected) colors.accentSubtle else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(Radius.small))
            .drawBehind {
                if (selected) drawRect(colors.accent, Offset(0f, size.height * 0.25f), Size(Stroke.mark.toPx(), size.height * 0.5f))
            }
            .selectable(selected, interactionSource = source, indication = LocalIndication.current, role = Role.Tab, onClick = onClick)
            .padding(start = Spacing.s + Spacing.xxs, end = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            Box(Modifier.width(14.dp)) { leading() }
        }
        Text(
            label,
            Modifier.weight(1f),
            style = if (selected) Mizan.type.bodyStrong else Mizan.type.body,
            color = if (selected || hovered) colors.textPrimary else colors.textSecondary,
        )
        if (detail != null) {
            Text(detail, Modifier.padding(start = Spacing.xs), style = Mizan.type.numeric, color = if (selected) colors.textSecondary else colors.textTertiary)
        }
    }
}

/** The small spaced capitals that head a run of [VerticalTab]s. */
@Composable
fun VerticalTabHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.padding(start = Spacing.s + Spacing.xxs, top = Spacing.l, bottom = Spacing.xs),
        style = Mizan.type.label,
        color = Mizan.colors.textTertiary,
    )
}

/**
 * A destination in the phone's bar along the bottom: its name alone, small. The open one
 * is in sage with a short sage rule along its top edge, where it meets the page.
 */
@Composable
fun TabBarItem(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Mizan.colors
    Box(
        modifier
            .fillMaxHeight()
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .drawBehind {
                if (selected) drawRect(colors.accent, Offset(size.width / 2 - 12.dp.toPx(), 0f), Size(24.dp.toPx(), Stroke.mark.toPx()))
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = if (selected) Mizan.type.bodyStrong.copy(fontSize = Mizan.type.caption.fontSize) else Mizan.type.caption,
            color = if (selected) colors.accent else colors.textSecondary,
        )
    }
}
