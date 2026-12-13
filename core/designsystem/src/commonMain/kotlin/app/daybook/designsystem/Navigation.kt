package app.daybook.designsystem

import androidx.compose.foundation.clickable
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
