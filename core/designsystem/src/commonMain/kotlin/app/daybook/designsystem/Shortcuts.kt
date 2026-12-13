package app.daybook.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/**
 * A keyboard shortcut. `primary` means Cmd on Apple platforms and Ctrl elsewhere, so
 * a shortcut is declared once and both matched and displayed per platform.
 */
data class Shortcut(val key: Key, val label: String, val primary: Boolean = false, val shift: Boolean = false) {
    fun matches(event: KeyEvent): Boolean {
        if (event.type != KeyEventType.KeyDown || event.key != key) return false
        val primaryDown = if (Platform.isApple) event.isMetaPressed else event.isCtrlPressed
        val otherDown = if (Platform.isApple) event.isCtrlPressed else event.isMetaPressed
        return primaryDown == primary && event.isShiftPressed == shift && !otherDown && !event.isAltPressed
    }

    val display: String
        get() = buildString {
            if (Platform.isApple) {
                if (shift) append('⇧')
                if (primary) append('⌘')
                append(label)
            } else {
                if (primary) append("Ctrl+")
                if (shift) append("Shift+")
                append(label)
            }
        }
}

/** Shortcut text shown beside an action, e.g. in menus and hints. */
@Composable
fun ShortcutHint(shortcut: Shortcut, modifier: Modifier = Modifier, color: Color = Mizan.colors.textTertiary) {
    // A phone has no keys to press: its shortcuts are never shown.
    if (LocalTouch.current) return
    Text(shortcut.display, modifier, style = Mizan.type.numeric, color = color)
}
