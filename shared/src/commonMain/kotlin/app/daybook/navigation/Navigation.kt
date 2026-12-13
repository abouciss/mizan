package app.daybook.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.Motion
import app.daybook.designsystem.Shortcut
import app.daybook.feature.calendar.CalendarScreen
import app.daybook.feature.courses.CoursesScreen
import app.daybook.feature.plan.PlanScreen
import app.daybook.feature.settings.SettingsScreen
import app.daybook.feature.tasks.TasksScreen
import app.daybook.feature.today.TodayScreen
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject
import kotlin.reflect.KClass
import androidx.compose.runtime.key

/*
 * Navigation: type-safe routes with JetBrains navigation-compose.
 *
 * Routes are @Serializable types, so destinations with arguments (a course's detail
 * page, say) are ordinary data classes checked by the compiler. Top-level sections
 * keep their own back stack and state when you switch between them.
 *
 * A destination is added here only together with its screen, so the navigation never
 * offers a section that does nothing.
 */

@Serializable data object TodayRoute

@Serializable data object TasksRoute

@Serializable data object CalendarRoute

@Serializable data object PlanRoute

@Serializable data object CoursesRoute

@Serializable data object SettingsRoute

/** Sections reachable from the navigation, in its order. */
enum class TopLevel(val label: String, val route: Any, val shortcut: Shortcut, val icon: MizanIcon) {
    Today("Today", TodayRoute, AppShortcuts.GoToToday, MizanIcon.Today),
    Tasks("Tasks", TasksRoute, AppShortcuts.GoToTasks, MizanIcon.Tasks),
    Calendar("Calendar", CalendarRoute, AppShortcuts.GoToCalendar, MizanIcon.Calendar),
    Plan("Plan", PlanRoute, AppShortcuts.GoToPlan, MizanIcon.Plan),
    Courses("Courses", CoursesRoute, AppShortcuts.GoToCourses, MizanIcon.Courses),
    Settings("Settings", SettingsRoute, AppShortcuts.GoToSettings, MizanIcon.Settings),
    ;

    internal val routeClass: KClass<*> get() = route::class

    companion object {
        /** The phone's dock: five destinations within a thumb's reach. Settings opens from the journal's header. */
        val phoneBar = listOf(Today, Tasks, Calendar, Courses, Plan)
    }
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
        composable<TodayRoute> {
            val calendar = koinInject<CalendarRequests>()
            TodayScreen(
                onOpenTasks = { navController.navigateTo(TopLevel.Tasks) },
                onOpenSettings = { navController.navigateTo(TopLevel.Settings) },
                onOpenDay = { date, key ->
                    calendar.open(date, key)
                    navController.navigateTo(TopLevel.Calendar)
                },
                onOpenPlan = { navController.navigateTo(TopLevel.Plan) },
            )
        }
        composable<TasksRoute> { TasksScreen() }
        composable<CalendarRoute> { CalendarScreen() }
        composable<PlanRoute> { PlanScreen() }
        composable<CoursesRoute> { CoursesScreen() }
        composable<SettingsRoute> { SettingsScreen(onBack = { navController.navigateTo(TopLevel.Today) }) }
    }
}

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
