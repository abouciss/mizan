package app.daybook.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import app.daybook.designsystem.LocalFolio
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Motion
import app.daybook.designsystem.Shortcut
import app.daybook.feature.calendar.CalendarScreen
import app.daybook.feature.courses.CoursesScreen
import app.daybook.feature.plan.PlanScreen
import app.daybook.feature.settings.SettingsScreen
import app.daybook.feature.tasks.TasksScreen
import app.daybook.feature.today.TodayScreen
import kotlinx.serialization.Serializable
import kotlin.reflect.KClass

/*
 * Navigation: type-safe routes with JetBrains navigation-compose.
 *
 * Routes are @Serializable types, so destinations with arguments (a course's detail
 * page, say) are ordinary data classes checked by the compiler. Top-level sections
 * keep their own back stack and state when you switch between them.
 *
 * A destination is added here only together with its screen, so the masthead never
 * offers a section that does nothing.
 */

@Serializable data object TodayRoute

@Serializable data object TasksRoute

@Serializable data object CalendarRoute

@Serializable data object PlanRoute

@Serializable data object CoursesRoute

@Serializable data object SettingsRoute

/** Sections reachable from the masthead, in the order of its index. */
enum class TopLevel(val label: String, val route: Any, val shortcut: Shortcut) {
    Today("Today", TodayRoute, AppShortcuts.GoToToday),
    Tasks("Tasks", TasksRoute, AppShortcuts.GoToTasks),
    Calendar("Calendar", CalendarRoute, AppShortcuts.GoToCalendar),
    Plan("Plan", PlanRoute, AppShortcuts.GoToPlan),
    Courses("Courses", CoursesRoute, AppShortcuts.GoToCourses),
    Settings("Settings", SettingsRoute, AppShortcuts.GoToSettings),
    ;

    /** The section's number in the index: "01" for Today. */
    val number: String get() = (ordinal + 1).toString().padStart(2, '0')

    internal val routeClass: KClass<*> get() = route::class
}

@Composable
fun DaybookNavHost(navController: NavHostController, modifier: Modifier = Modifier) {
    NavHost(
        navController = navController,
        startDestination = TodayRoute,
        modifier = modifier,
        // A short cross-fade: enough to register the change, never in the way.
        enterTransition = { fadeIn(tween(Motion.standard)) },
        exitTransition = { fadeOut(tween(Motion.fast)) },
        popEnterTransition = { fadeIn(tween(Motion.standard)) },
        popExitTransition = { fadeOut(tween(Motion.fast)) },
    ) {
        composable<TodayRoute> { Folio(TopLevel.Today) { TodayScreen(onOpenTasks = { navController.navigateTo(TopLevel.Tasks) }) } }
        composable<TasksRoute> { Folio(TopLevel.Tasks) { TasksScreen() } }
        composable<CalendarRoute> { Folio(TopLevel.Calendar) { CalendarScreen() } }
        composable<PlanRoute> { Folio(TopLevel.Plan) { PlanScreen() } }
        composable<CoursesRoute> { Folio(TopLevel.Courses) { CoursesScreen() } }
        composable<SettingsRoute> { Folio(TopLevel.Settings) { SettingsScreen() } }
    }
}

/** Gives a section's screen its number, which its header shows. */
@Composable
private fun Folio(section: TopLevel, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalFolio provides section.number, content = content)

/** Switches section, restoring where the user left it. */
fun NavHostController.navigateTo(section: TopLevel) {
    navigate(section.route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
fun NavHostController.currentTopLevel(): TopLevel? {
    val entry by currentBackStackEntryAsState()
    val destination = entry?.destination ?: return null
    return TopLevel.entries.firstOrNull { section -> destination.hierarchy.any { it.hasRoute(section.routeClass) } }
}
