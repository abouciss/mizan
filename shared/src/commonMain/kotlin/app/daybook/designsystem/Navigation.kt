package app.daybook.designsystem

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role

/**
 * Sidebar entry. The current section gets a neutral fill and strong text; the
 * keyboard shortcut appears on hover so it is discoverable without adding noise.
 */
@Composable
fun NavItem(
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
            .fillMaxWidth()
            .height(Dimension.controlHeight)
            .background(if (selected) colors.selected else Color.Transparent, RoundedCornerShape(Radius.small))
            .clickable(interactionSource = source, indication = androidx.compose.foundation.LocalIndication.current, role = Role.Tab, onClick = onClick)
            .padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            style = if (selected) Daybook.type.bodyStrong else Daybook.type.body,
            color = if (selected) colors.textPrimary else colors.textSecondary,
        )
        Spacer(Modifier.weight(1f))
        if (shortcut != null && hovered) ShortcutHint(shortcut)
    }
}
