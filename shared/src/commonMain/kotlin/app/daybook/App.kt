package app.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.DaybookTheme
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.NavItem
import app.daybook.designsystem.Shortcut
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.VerticalHairline
import app.daybook.feature.settings.SettingsScreen
import app.daybook.feature.settings.SettingsViewModel
import app.daybook.feature.settings.ThemePreference
import app.daybook.feature.tasks.QuickAdd
import app.daybook.feature.tasks.TasksScreen
import org.koin.compose.viewmodel.koinViewModel

/**
 * Top-level sections. Only sections that exist are listed: Today, Calendar and
 * Courses join as their milestones land, so the sidebar never offers a dead end.
 */
enum class Section(val label: String, val shortcut: Shortcut) {
    Tasks("Tasks", AppShortcuts.GoToTasks),
    Settings("Settings", AppShortcuts.GoToSettings),
}

@Composable
fun App() {
    val settings: SettingsViewModel = koinViewModel()
    val theme by settings.theme.collectAsStateWithLifecycle()
    val dark = when (theme) {
        ThemePreference.Dark -> true
        ThemePreference.Light -> false
        ThemePreference.System -> isSystemInDarkTheme()
    }

    DaybookTheme(dark) {
        var section by rememberSaveable { mutableStateOf(Section.Tasks) }
        var quickAddOpen by remember { mutableStateOf(false) }
        val rootFocus = remember { FocusRequester() }
        LaunchedEffect(Unit) { rootFocus.requestFocus() }

        Box(
            Modifier
                .fillMaxSize()
                .background(Daybook.colors.background)
                .onPreviewKeyEvent { event ->
                    when {
                        AppShortcuts.NewTask.matches(event) -> { quickAddOpen = true; true }
                        quickAddOpen -> false
                        else -> Section.entries.firstOrNull { it.shortcut.matches(event) }
                            ?.let { section = it; true } ?: false
                    }
                }
                // Holds focus when nothing else does, so shortcuts work from the first keypress.
                .focusRequester(rootFocus)
                .focusable(),
        ) {
            Row(Modifier.fillMaxSize()) {
                Sidebar(section, onSelect = { section = it }, onNewTask = { quickAddOpen = true })
                VerticalHairline()
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    when (section) {
                        Section.Tasks -> TasksScreen()
                        Section.Settings -> SettingsScreen()
                    }
                }
            }
            if (quickAddOpen) QuickAdd(onClose = { quickAddOpen = false; rootFocus.requestFocus() })
        }
    }
}

@Composable
private fun Sidebar(current: Section, onSelect: (Section) -> Unit, onNewTask: () -> Unit) {
    Column(
        Modifier
            .width(Dimension.sidebarWidth)
            .fillMaxHeight()
            .background(Daybook.colors.sidebar)
            .padding(horizontal = Spacing.s, vertical = Spacing.l),
        verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
    ) {
        NavItem("New task", selected = false, onClick = onNewTask, shortcut = AppShortcuts.NewTask)
        Spacer(Modifier.padding(top = Spacing.m))
        Section.entries.filter { it != Section.Settings }.forEach {
            NavItem(it.label, selected = it == current, onClick = { onSelect(it) }, shortcut = it.shortcut)
        }
        Spacer(Modifier.weight(1f))
        NavItem(Section.Settings.label, selected = current == Section.Settings, onClick = { onSelect(Section.Settings) }, shortcut = Section.Settings.shortcut)
    }
}
