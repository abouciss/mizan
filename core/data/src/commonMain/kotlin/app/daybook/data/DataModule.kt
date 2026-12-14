package app.daybook.data

import app.daybook.domain.repository.CalendarFeeds
import app.daybook.data.db.DaybookDatabase
import app.daybook.domain.repository.AssignmentRepository
import app.daybook.domain.repository.CalendarRepository
import app.daybook.domain.repository.CourseRepository
import app.daybook.domain.repository.GradeRepository
import app.daybook.domain.repository.SettingsRepository
import app.daybook.data.sync.KtorSyncApi
import app.daybook.data.sync.SyncApi
import app.daybook.data.sync.SyncController
import app.daybook.data.sync.SyncEngine
import app.daybook.data.sync.platformDeviceName
import app.daybook.data.sync.platformHttpClient
import app.daybook.data.sync.syncHttpClient
import app.daybook.domain.repository.StudySessionRepository
import app.daybook.domain.repository.SyncAccount
import app.daybook.domain.repository.TaskRepository
import org.koin.core.module.Module
import org.koin.core.module.dsl.singleOf
import org.koin.dsl.bind
import org.koin.dsl.module
import kotlinx.datetime.TimeZone
import kotlin.time.Clock

/**
 * Platform pieces of the data layer: an SqlDriver (schema created or migrated),
 * AppDispatchers and StorageInfo.
 */
expect fun platformDataModule(): Module

/** Repositories are bound to their domain interfaces; nothing outside this module sees the Local* classes. */
val dataModule = module {
    single { DaybookDatabase(get()) }
    single<Clock> { Clock.System }
    single<TimeZone> { TimeZone.currentSystemDefault() }

    singleOf(::LocalTaskRepository) bind TaskRepository::class
    singleOf(::LocalCourseRepository) bind CourseRepository::class
    singleOf(::LocalGradeRepository) bind GradeRepository::class
    singleOf(::LocalAssignmentRepository) bind AssignmentRepository::class
    singleOf(::LocalCalendarRepository) bind CalendarRepository::class
    singleOf(::LocalStudySessionRepository) bind StudySessionRepository::class
    singleOf(::LocalSettingsRepository) bind SettingsRepository::class

    single<SyncApi> { KtorSyncApi(syncHttpClient(platformHttpClient())) }
    single<CalendarFeeds> { KtorCalendarFeeds(platformHttpClient()) }
    single { SyncEngine(get(), get(), get(), get(), get(), deviceName = platformDeviceName()) }
    single { SyncController(get(), get(), get(), get(), get()) } bind SyncAccount::class
}

fun dataModules(): List<Module> = listOf(platformDataModule(), dataModule)
