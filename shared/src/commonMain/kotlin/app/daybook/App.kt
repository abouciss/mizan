package app.daybook

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import app.daybook.designsystem.IndexBarItem
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.DaybookTheme
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.LocalCourseColors
import app.daybook.designsystem.NavItem
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Button
import app.daybook.designsystem.Text
import app.daybook.domain.DayTicker
import app.daybook.domain.formatLongDate
import app.daybook.domain.formatTime
import app.daybook.domain.isoWeekNumber
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import app.daybook.domain.repository.ThemePreference
import app.daybook.feature.settings.SettingsViewModel
import app.daybook.feature.tasks.QuickAdd
import app.daybook.navigation.DaybookNavHost
import app.daybook.navigation.TopLevel
import app.daybook.navigation.currentTopLevel
import app.daybook.navigation.navigateTo
import org.koin.compose.viewmodel.koinViewModel

/** Root of the UI on every platform: theme, masthead, navigation and global shortcuts. */
@Composable
fun App() {
    val settings: SettingsViewModel = koinViewModel()
    val theme by settings.theme.collectAsStateWithLifecycle()
    val courseColors by settings.courseColors.collectAsStateWithLifecycle()
    val dark = when (theme) {
        ThemePreference.Dark -> true
        ThemePreference.Light -> false
        ThemePreference.System -> isSystemInDarkTheme()
    }

    DaybookTheme(dark) {
        CompositionLocalProvider(LocalCourseColors provides courseColors) {
            val navController = rememberNavController()
            val current = navController.currentTopLevel()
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
                            else -> TopLevel.entries.firstOrNull { it.shortcut.matches(event) }
                                ?.let { navController.navigateTo(it); true } ?: false
                        }
                    }
                    // Holds focus when nothing else does, so shortcuts work from the first keypress.
                    .focusRequester(rootFocus)
                    .focusable(),
            ) {
                // Clear of a phone's notch, status bar and home indicator (nothing on desktop).
                BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                    val phone = maxWidth < Dimension.phoneMaxWidth
                    Column(Modifier.fillMaxSize()) {
                        if (phone) {
                            PhoneHeader(onNewTask = { quickAddOpen = true })
                        } else {
                            Masthead(current, onSelect = navController::navigateTo, onNewTask = { quickAddOpen = true })
                        }
                        DaybookNavHost(navController, Modifier.weight(1f).fillMaxWidth())
                        if (phone) IndexBar(current, onSelect = navController::navigateTo)
                    }
                }
                if (quickAddOpen) QuickAdd(onClose = { quickAddOpen = false; rootFocus.requestFocus() })
            }
        }
    }
}

/**
 * The register across the top of every screen: the wordmark, the numbered index of
 * sections, and on the right the new-task action and the present moment (date, week,
 * and the time in vermilion). A double rule closes it off from the page.
 */
@Composable
private fun Masthead(current: TopLevel?, onSelect: (TopLevel) -> Unit, onNewTask: () -> Unit) {
    val colors = Daybook.colors
    val ticker = koinInject<DayTicker>()
    val now by ticker.minutes.collectAsStateWithLifecycle(ticker.now())
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(Dimension.mastheadHeight)
            .drawBehind {
                // Double rule: a structural line with a hairline just beneath it.
                val y = size.height - 4.dp.toPx()
                drawRect(colors.rule, Offset(Spacing.xl.toPx(), y), Size(size.width - Spacing.xl.toPx() * 2, 1.dp.toPx()))
                drawRect(colors.rule, Offset(Spacing.xl.toPx(), y + 3.dp.toPx()), Size(size.width - Spacing.xl.toPx() * 2, 1.dp.toPx()))
            }
            .padding(start = Spacing.xl, end = Spacing.xl, bottom = 4.dp),
    ) {
        // Below this width the date gives way to the index; the time always stays.
        val showDate = maxWidth > 1120.dp
        val showWordmark = maxWidth > 860.dp
        Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
            if (showWordmark) {
                Text("Daybook", Modifier.padding(end = Spacing.xl), style = Daybook.type.heading.copy(fontSize = Daybook.type.title.fontSize * 0.75f))
            }
            TopLevel.entries.forEach {
                NavItem(it.number, it.label, selected = it == current, onClick = { onSelect(it) }, shortcut = it.shortcut)
            }
            Spacer(Modifier.weight(1f))
            Button("New task", onNewTask, Modifier.padding(end = Spacing.m))
            if (showDate) {
                Text(
                    "${formatLongDate(now.date)}  ·  Week ${isoWeekNumber(now.date)}",
                    Modifier.padding(end = Spacing.m),
                    style = Daybook.type.caption,
                    color = colors.textSecondary,
                )
            }
            Text(formatTime(now.time), style = Daybook.type.numeric, color = colors.accent)
        }
    }
}

/**
 * The masthead as a phone has room for it: the wordmark, the new-task action and the
 * time, over the same double rule. The index moves to the bottom, within reach.
 */
@Composable
private fun PhoneHeader(onNewTask: () -> Unit) {
    val colors = Daybook.colors
    val ticker = koinInject<DayTicker>()
    val now by ticker.minutes.collectAsStateWithLifecycle(ticker.now())
    Row(
        Modifier
            .fillMaxWidth()
            .height(Dimension.mastheadHeight - 8.dp)
            .drawBehind {
                val y = size.height - 4.dp.toPx()
                drawRect(colors.rule, Offset(Spacing.l.toPx(), y), Size(size.width - Spacing.l.toPx() * 2, 1.dp.toPx()))
                drawRect(colors.rule, Offset(Spacing.l.toPx(), y + 3.dp.toPx()), Size(size.width - Spacing.l.toPx() * 2, 1.dp.toPx()))
            }
            .padding(start = Spacing.l, end = Spacing.l, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Daybook", style = Daybook.type.heading.copy(fontSize = Daybook.type.title.fontSize * 0.75f))
        Spacer(Modifier.weight(1f))
        Button("New task", onNewTask, Modifier.padding(end = Spacing.s))
        Text(formatTime(now.time), style = Daybook.type.numeric, color = colors.accent)
    }
}

/** The numbered index of sections along the bottom of a phone, under a double rule. */
@Composable
private fun IndexBar(current: TopLevel?, onSelect: (TopLevel) -> Unit) {
    val colors = Daybook.colors
    Row(
        Modifier
            .fillMaxWidth()
            .height(Dimension.indexBarHeight)
            .drawBehind {
                drawRect(colors.rule, Offset.Zero, Size(size.width, 1.dp.toPx()))
                drawRect(colors.rule, Offset(0f, 3.dp.toPx()), Size(size.width, 1.dp.toPx()))
            }
            .padding(top = 4.dp),
    ) {
        TopLevel.entries.forEach {
            IndexBarItem(it.number, it.label, selected = it == current, onClick = { onSelect(it) }, modifier = Modifier.weight(1f))
        }
    }
}
