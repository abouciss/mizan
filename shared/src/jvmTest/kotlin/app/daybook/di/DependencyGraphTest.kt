package app.daybook.di

import app.cash.sqldelight.db.SqlDriver
import app.daybook.data.StorageInfo
import app.daybook.data.createInMemoryDriver
import app.daybook.domain.repository.AssignmentRepository
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.SettingsRepository
import app.daybook.domain.repository.StudySessionRepository
import app.daybook.domain.repository.TaskRepository
import app.daybook.feature.settings.SettingsViewModel
import app.daybook.feature.tasks.QuickAddViewModel
import app.daybook.feature.tasks.TasksViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.Test

/**
 * Builds the real module list the apps use (with only the database file swapped for
 * memory) and resolves everything, so a missing or mis-typed binding fails here
 * rather than at launch.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DependencyGraphTest {
    @AfterTest fun tearDown() {
        stopKoin()
        Dispatchers.resetMain()
    }

    @Test fun everyRepositoryAndViewModelResolves() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        val testOverrides = module {
            single<SqlDriver> { createInMemoryDriver() }
            single { StorageInfo("memory") }
        }
        val koin = startKoin {
            allowOverride(true)
            modules(appModules() + testOverrides)
        }.koin

        koin.get<TaskRepository>()
        koin.get<CourseRepository>()
        koin.get<AssignmentRepository>()
        koin.get<CalendarRepository>()
        koin.get<StudySessionRepository>()
        koin.get<SettingsRepository>()
        koin.get<TasksViewModel>()
        koin.get<app.daybook.feature.today.TodayViewModel>()
        koin.get<QuickAddViewModel>()
        koin.get<SettingsViewModel>()
        koin.get<app.daybook.feature.settings.SyncSettingsViewModel>()
        koin.get<app.daybook.domain.repository.SyncAccount>()
        koin.get<app.daybook.feature.plan.PlanViewModel>()
        koin.get<app.daybook.feature.calendar.CalendarViewModel>()
        koin.get<app.daybook.feature.courses.CoursesViewModel>()
    }
}
