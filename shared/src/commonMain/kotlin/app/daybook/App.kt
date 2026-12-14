package app.daybook

import app.daybook.feature.timer.SidebarTimer
import app.daybook.feature.timer.TimerController
import app.daybook.feature.timer.TimerPill
import app.daybook.feature.timer.TimerPillHeight
import app.daybook.feature.timer.TimerSheet
import androidx.compose.animation.core.tween
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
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
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.MizanMark
import app.daybook.designsystem.MizanTheme
import app.daybook.designsystem.SidebarItem
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Dock
import app.daybook.designsystem.DockAction
import app.daybook.designsystem.DockItem
import app.daybook.designsystem.LocalDockClearance
import app.daybook.designsystem.LocalOverlayHost
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.Motion
import app.daybook.designsystem.OverlayHost
import app.daybook.designsystem.OverlayLayer
import app.daybook.designsystem.ProvideTouch
import app.daybook.designsystem.dismissKeyboardOnPull
import app.daybook.designsystem.dismissKeyboardOnTap
import app.daybook.designsystem.keyboardVisible
import app.daybook.designsystem.rememberDismissKeyboard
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
 * page at a time, opening on today, with the destinations in a dock floating over the
 * bottom of the page, and details, menus and editors rising as sheets.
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

    // The status bar, and the keyboard's own colours, follow the app's theme.
    SystemAppearance(dark)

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
                ProvideTouch(phone) {
                    val quickAdd = @Composable {
                        if (quickAddOpen) QuickAdd(onClose = { quickAddOpen = false; rootFocus.requestFocus() })
                    }
                    if (phone) {
                        PhoneShell(navController, current, onNewTask = { quickAddOpen = true }, overlays = quickAdd)
                    } else {
                        DesktopShell(navController, current, compactSidebar = maxWidth < 900.dp, onNewTask = { quickAddOpen = true })
                        quickAdd()
                    }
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
        SidebarTimer(Modifier.padding(bottom = Spacing.m))
        SidebarItem(TopLevel.Settings.label, selected = current == TopLevel.Settings, onClick = { onSelect(TopLevel.Settings) }, shortcut = TopLevel.Settings.shortcut)
        Hairline(Modifier.padding(vertical = Spacing.s))
        Text(formatTime(now.time), Modifier.padding(start = Spacing.m), style = Mizan.type.numeric, color = colors.accent)
    }
}

/**
 * The journal: the page fills the screen, and the destinations float over its foot in
 * the dock, beside a round button for a new task from anywhere. Settings opens from the
 * journal's header.
 *
 * The keyboard is handled here once for every screen (see Keyboard.kt in the design
 * system): the page ends at the keyboard's top, the dock steps down out of its way, a tap
 * on bare page or a pull of the page puts it away, and moving to another destination
 * never leaves it behind. Sheets and menus rise on the overlay layer above it all.
 */
@Composable
private fun PhoneShell(navController: NavHostController, current: TopLevel?, onNewTask: () -> Unit, overlays: @Composable () -> Unit) {
    val colors = Mizan.colors
    val density = LocalDensity.current
    val overlay = remember { OverlayHost() }
    val keyboardUp = keyboardVisible()
    val dismissKeyboard = rememberDismissKeyboard()
    // The dock rides into the home indicator's band, as far as stays clear of it.
    val homeIndicator = with(density) { WindowInsets.navigationBars.getBottom(this).toDp() }
    val dockGap = (homeIndicator - 14.dp).coerceAtLeast(Spacing.m)
    // A running study timer rides above the dock; the page leaves room for it too.
    val timerRunning = koinInject<TimerController>().timer.collectAsStateWithLifecycle().value != null
    var timerOpen by remember { mutableStateOf(false) }
    val clearance = when {
        keyboardUp -> Spacing.l
        timerRunning -> Dimension.dockHeight + dockGap + Spacing.xl + TimerPillHeight + Spacing.s
        else -> Dimension.dockHeight + dockGap + Spacing.xl
    }
    LaunchedEffect(current) { dismissKeyboard() }

    Box(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .dismissKeyboardOnTap()
            .dismissKeyboardOnPull(),
    ) {
        CompositionLocalProvider(LocalOverlayHost provides overlay, LocalDockClearance provides clearance) {
            DaybookNavHost(
                navController,
                Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .imePadding(),
            )
            AnimatedVisibility(
                !keyboardUp,
                Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(tween(Motion.sheet)) { it } + fadeIn(tween(Motion.standard)),
                exit = slideOutVertically(tween(Motion.standard)) { it } + fadeOut(tween(Motion.fast)),
            ) {
              Column(
                  Modifier
                      .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal))
                      .padding(horizontal = Dimension.dockInset)
                      .padding(bottom = dockGap)
                      .widthIn(max = 520.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                TimerPill(onOpen = { timerOpen = true }, Modifier.padding(bottom = Spacing.s).height(TimerPillHeight))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Dock(
                        TopLevel.phoneBar.map { DockItem(it.label, it.icon) },
                        selected = TopLevel.phoneBar.indexOf(current),
                        onSelect = { i ->
                            dismissKeyboard()
                            navController.navigateTo(TopLevel.phoneBar[i])
                        },
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(Spacing.s + Spacing.xxs))
                    DockAction(MizanIcon.Add, "New task", onClick = { dismissKeyboard(); onNewTask() })
                }
              }
            }
            if (timerOpen) TimerSheet(onDismiss = { timerOpen = false })
            overlays()
            OverlayLayer(overlay)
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
