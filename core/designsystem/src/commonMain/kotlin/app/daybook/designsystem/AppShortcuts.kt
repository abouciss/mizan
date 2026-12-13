package app.daybook.designsystem

import androidx.compose.ui.input.key.Key

/** Every shortcut in the app, declared once. Settings lists these for reference. */
object AppShortcuts {
    val NewTask = Shortcut(Key.N, "N", primary = true)
    val GoToToday = Shortcut(Key.One, "1", primary = true)
    val GoToTasks = Shortcut(Key.Two, "2", primary = true)
    val GoToCalendar = Shortcut(Key.Three, "3", primary = true)
    val GoToPlan = Shortcut(Key.Four, "4", primary = true)
    val GoToCourses = Shortcut(Key.Five, "5", primary = true)
    val GoToSettings = Shortcut(Key.Comma, ",", primary = true)
    val Undo = Shortcut(Key.Z, "Z", primary = true)
    val ToggleDetails = Shortcut(Key.I, "I", primary = true)

    // List navigation (no modifier).
    val Edit = Shortcut(Key.Enter, "Enter")
    val Complete = Shortcut(Key.Spacebar, "Space")
    val Delete = Shortcut(Key.Delete, "Del")

    private val priorityKeys = listOf(Key.Zero, Key.One, Key.Two, Key.Three)

    /** Plain digit keys 0–3 set priority (none, low, medium, high) on the selected task. */
    fun priority(level: Int) = Shortcut(priorityKeys[level], level.toString())

    /** Shown in Settings. Plain-key list navigation is described, not matched, from here. */
    val reference: List<Pair<String, String>>
        get() = listOf(
            "New task" to NewTask.display,
            "Go to Today" to GoToToday.display,
            "Go to Tasks" to GoToTasks.display,
            "Go to Calendar" to GoToCalendar.display,
            "Go to Plan" to GoToPlan.display,
            "Go to Courses" to GoToCourses.display,
            "Go to Settings" to GoToSettings.display,
            "Move selection" to "↑ ↓  or  J K",
            "Complete / reopen" to Complete.display,
            "Edit title and date" to Edit.display,
            "Show or hide task details" to ToggleDetails.display,
            "Delete" to "${Delete.display} or Backspace",
            "Priority: none, low, medium, high" to "0  1  2  3",
            "While adding: priority, estimate, course" to "!!   ~45m   #code",
            "While adding: time, repeat" to "14:00   every mon",
            "Calendar: previous, next period" to "←  →",
            "Calendar: today; day, week, month view" to "T   D  W  M",
            "Calendar: new item, go to date" to "N   G",
            "Plan: replan from now, study hours" to "R   H",
            "Undo" to Undo.display,
            "Close, cancel" to "Esc",
        )
}
