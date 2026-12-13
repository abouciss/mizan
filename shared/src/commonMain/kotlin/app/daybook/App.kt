package app.daybook

import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.LocalCourseColors
import app.daybook.designsystem.LocalTouch
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanMark
import app.daybook.designsystem.MizanTheme
import app.daybook.designsystem.SidebarItem
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.TabBarItem
import app.daybook.designsystem.Text
import app.daybook.designsystem.VerticalHairline
import app.daybook.designsystem.Wordmark
import app.daybook.domain.DayTicker
import app.daybook.domain.formatTime
import app.daybook.domain.isoWeekNumber
import app.daybook.domain.repository.ThemePreference
import app.daybook.feature.settings.SettingsViewModel
import app.daybook.feature.tasks.QuickAdd
import app.daybook.navigation.DaybookNavHost
import app.daybook.navigation.TopLevel
import app.daybook.navigation.currentTopLevel
import app.daybook.navigation.navigateTo
import kotlinx.coroutines.delay
import kotlinx.datetime.format
import kotlinx.datetime.format.DayOfWeekNames
import kotlinx.datetime.format.MonthNames
import kotlinx.datetime.LocalDate
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Root of the UI on every platform: theme, navigation and global shortcuts.
 *
 * Two compositions share one identity. A desktop window is a workspace: the navigation
 * column on the desk at the left, the page in the middle, and whatever supports the page
 * (a timeline, details, a plan) in the margin at its right. A phone is a journal: one
 * page at a time, opening on today, with the destinations in a quiet bar at the bottom.
 *
 * @param splash show the mark on sage for a moment at launch (iPhone; a desktop window
 *   opens straight onto the work)
 */
@Composable
fun App(splash: Boolean = false) {
    val settings: SettingsViewModel = koinViewModel()
    val theme by settings.theme.collectAsStateWithLifecycle()
    val courseColors by settings.courseColors.collectAsStateWithLifecycle()
    val dark = when (theme) {
        ThemePreference.Dark -> true
        ThemePreference.Light -> false
        ThemePreference.System -> isSystemInDarkTheme()
    }

    MizanTheme(dark) {
        CompositionLocalProvider(LocalCourseColors provides courseColors) {
            val navController = rememberNavController()
            val current = navController.currentTopLevel()
            var quickAddOpen by remember { mutableStateOf(false) }
            val rootFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { rootFocus.requestFocus() }

            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .background(Mizan.colors.background)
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
                val phone = maxWidth < Dimension.phoneMaxWidth
                CompositionLocalProvider(LocalTouch provides phone) {
                    if (phone) {
                        PhoneShell(navController, current)
                    } else {
                        DesktopShell(navController, current, compactSidebar = maxWidth < 900.dp, onNewTask = { quickAddOpen = true })
                    }
                    if (quickAddOpen) QuickAdd(onClose = { quickAddOpen = false; rootFocus.requestFocus() })
                }
                if (splash) Splash()
            }
        }
    }
}

/** The workspace: navigation column, then the page, which screens divide further as they need. */
@Composable
private fun DesktopShell(navController: NavHostController, current: TopLevel?, compactSidebar: Boolean, onNewTask: () -> Unit) {
    Row(Modifier.fillMaxSize()) {
        Sidebar(
            current,
            onSelect = navController::navigateTo,
            onNewTask = onNewTask,
            modifier = Modifier.width(if (compactSidebar) Dimension.compactSidebarWidth else Dimension.sidebarWidth).fillMaxHeight(),
        )
        VerticalHairline()
        DaybookNavHost(navController, Modifier.weight(1f).fillMaxHeight().background(Mizan.colors.surface))
    }
}

/**
 * The desktop's navigation column, on the desk: the mark and the name, where you are in
 * time (the day, the week, the minute), the destinations, and Settings at the foot.
 */
@Composable
private fun Sidebar(current: TopLevel?, onSelect: (TopLevel) -> Unit, onNewTask: () -> Unit, modifier: Modifier) {
    val colors = Mizan.colors
    val ticker = koinInject<DayTicker>()
    val now by ticker.minutes.collectAsStateWithLifecycle(ticker.now())
    Column(modifier.padding(horizontal = Spacing.m).padding(top = Spacing.xl, bottom = Spacing.l)) {
        Row(Modifier.padding(start = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            MizanMark(26.dp)
            Wordmark(Modifier.padding(start = Spacing.m), size = 15f)
        }
        // Personal context: the day as a heading, then its date and week in mono.
        Column(Modifier.padding(start = Spacing.xs, top = Spacing.xl, bottom = Spacing.l)) {
            Text(weekdayName(now.date), style = Mizan.type.annotation, color = colors.textPrimary)
            Text(
                "${dayAndMonth(now.date)} · W${isoWeekNumber(now.date)}",
                Modifier.padding(top = Spacing.xxs),
                style = Mizan.type.numeric,
                color = colors.textSecondary,
            )
        }
        TopLevel.entries.filter { it != TopLevel.Settings }.forEach {
            SidebarItem(it.label, selected = it == current, onClick = { onSelect(it) }, shortcut = it.shortcut)
        }
        Button("New task", onNewTask, Modifier.padding(top = Spacing.l).fillMaxWidth(), style = ButtonStyle.Secondary)
        Spacer(Modifier.weight(1f))
        SidebarItem(TopLevel.Settings.label, selected = current == TopLevel.Settings, onClick = { onSelect(TopLevel.Settings) }, shortcut = TopLevel.Settings.shortcut)
        Hairline(Modifier.padding(vertical = Spacing.s))
        Text(formatTime(now.time), Modifier.padding(start = Spacing.m), style = Mizan.type.numeric, color = colors.accent)
    }
}

/**
 * The journal: the page fills the screen; the bar at the bottom holds the destinations
 * a thumb reaches for. Settings opens from the journal's own header. While the keyboard
 * is up the bar steps aside, so the page keeps the room.
 */
@Composable
private fun PhoneShell(navController: NavHostController, current: TopLevel?) {
    val colors = Mizan.colors
    val keyboardUp = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Column(Modifier.fillMaxSize().background(colors.surface).windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        DaybookNavHost(navController, Modifier.weight(1f).fillMaxWidth())
        if (keyboardUp) {
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
        } else {
            Column(Modifier.fillMaxWidth().background(colors.background)) {
                Hairline(color = colors.rule)
                Row(Modifier.fillMaxWidth().height(Dimension.tabBarHeight)) {
                    TopLevel.phoneBar.forEach {
                        TabBarItem(it.label, selected = it == current, onClick = { navController.navigateTo(it) }, modifier = Modifier.weight(1f))
                    }
                }
                Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing))
            }
        }
    }
}

/** The mark on sage, for a moment at launch, then it fades to the journal. */
@Composable
private fun Splash() {
    var shown by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(650)
        shown = false
    }
    AnimatedVisibility(shown, exit = fadeOut(tween(360))) {
        Box(Modifier.fillMaxSize().background(Mizan.colors.brand), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                MizanMark(96.dp)
                Wordmark(Modifier.padding(top = Spacing.xl), size = 17f, color = Mizan.colors.onBrand)
            }
        }
    }
}

private fun weekdayName(date: LocalDate): String =
    date.format(LocalDate.Format { dayOfWeek(DayOfWeekNames.ENGLISH_FULL) })

private fun dayAndMonth(date: LocalDate): String =
    date.format(LocalDate.Format { day(); chars(" "); monthName(MonthNames.ENGLISH_ABBREVIATED) })
