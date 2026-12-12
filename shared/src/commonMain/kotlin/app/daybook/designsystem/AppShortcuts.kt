package app.daybook.designsystem

import androidx.compose.ui.input.key.Key

/** Every shortcut in the app, declared once. Settings lists these for reference. */
object AppShortcuts {
    val NewTask = Shortcut(Key.N, "N", primary = true)
    val GoToTasks = Shortcut(Key.One, "1", primary = true)
    val GoToSettings = Shortcut(Key.Comma, ",", primary = true)
    val Undo = Shortcut(Key.Z, "Z", primary = true)

    // List navigation (no modifier).
    val Edit = Shortcut(Key.Enter, "Enter")
    val Complete = Shortcut(Key.Spacebar, "Space")
    val Delete = Shortcut(Key.Delete, "Del")

    /** Shown in Settings. Plain-key list navigation is described, not matched, from here. */
    val reference: List<Pair<String, String>>
        get() = listOf(
            "New task" to NewTask.display,
            "Go to Tasks" to GoToTasks.display,
            "Go to Settings" to GoToSettings.display,
            "Move selection" to "↑ ↓  or  J K",
            "Complete / reopen" to Complete.display,
            "Edit" to Edit.display,
            "Delete" to "${Delete.display} or Backspace",
            "Undo" to Undo.display,
            "Close, cancel" to "Esc",
        )
}
