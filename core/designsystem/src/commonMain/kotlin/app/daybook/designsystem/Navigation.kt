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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role

/**
 * An entry of the masthead's index: its number in mono, its name in Mincho. The current
 * section is in full ink with a vermilion rule beneath; the keyboard shortcut appears
 * on hover so it is discoverable without adding noise.
 */
@Composable
fun NavItem(
    number: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shortcut: Shortcut? = null,
) {
    val colors = Daybook.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Row(
        modifier
            .fillMaxHeight()
            .clickable(interactionSource = source, indication = null, role = Role.Tab, onClick = onClick)
            .drawBehind {
                if (selected) drawRect(colors.accent, Offset(0f, size.height - Stroke.mark.toPx()), Size(size.width, Stroke.mark.toPx()))
            }
            .padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(number, Modifier.padding(end = Spacing.xs + Spacing.xxs), style = Daybook.type.index, color = if (selected) colors.accent else colors.textTertiary)
        Text(
            label,
            style = Daybook.type.body.copy(fontSize = Daybook.type.heading.fontSize),
            color = if (selected || hovered) colors.textPrimary else colors.textSecondary,
        )
        if (shortcut != null && hovered) ShortcutHint(shortcut, Modifier.padding(start = Spacing.xs))
    }
}

/**
 * One tab of a vertical tab list, like an entry in a ledger's index: the name, and on
 * the right a count or other figure. The open tab is in full ink on the deeper sheet,
 * marked by a vermilion rule at its left edge.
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
    val colors = Daybook.colors
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = Dimension.rowHeight)
            .background(if (selected) colors.accentSubtle else androidx.compose.ui.graphics.Color.Transparent)
            .drawBehind {
                if (selected) drawRect(colors.accent, Offset.Zero, Size(Stroke.mark.toPx(), size.height))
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
            style = Daybook.type.body,
            color = if (selected || hovered) colors.textPrimary else colors.textSecondary,
        )
        if (detail != null) {
            Text(detail, Modifier.padding(start = Spacing.xs), style = Daybook.type.numeric, color = if (selected) colors.textSecondary else colors.textTertiary)
        }
    }
}

/** The small spaced capitals that head a run of [VerticalTab]s. */
@Composable
fun VerticalTabHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier.padding(start = Spacing.s + Spacing.xxs, top = Spacing.l, bottom = Spacing.xs),
        style = Daybook.type.label,
        color = Daybook.colors.textTertiary,
    )
}

/**
 * An entry of the phone's index along the bottom: the section's number above its name,
 * both small. The open section is in full ink with a vermilion rule along its top edge,
 * where it meets the page.
 */
@Composable
fun IndexBarItem(
    number: String,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Daybook.colors
    androidx.compose.foundation.layout.Column(
        modifier
            .fillMaxHeight()
            .selectable(selected, role = Role.Tab, onClick = onClick)
            .drawBehind {
                if (selected) drawRect(colors.accent, Offset(size.width * 0.2f, 0f), Size(size.width * 0.6f, Stroke.mark.toPx()))
            }
            .padding(top = Spacing.s),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(number, style = Daybook.type.index, color = if (selected) colors.accent else colors.textTertiary)
        Text(
            label,
            Modifier.padding(top = Spacing.xxs),
            style = Daybook.type.caption.copy(fontFamily = Daybook.type.body.fontFamily),
            color = if (selected) colors.textPrimary else colors.textSecondary,
        )
    }
}
