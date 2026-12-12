package app.daybook.core

import app.daybook.db.DaybookDatabase
import app.daybook.feature.settings.SettingsRepository
import app.daybook.feature.settings.SettingsViewModel
import app.daybook.feature.tasks.QuickAddViewModel
import app.daybook.feature.tasks.TaskRepository
import app.daybook.feature.tasks.TasksViewModel
import kotlinx.datetime.TimeZone
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module
import kotlin.time.Clock

/**
 * Platform pieces: must provide SqlDriver, AppDispatchers and StorageInfo.
 */
expect fun platformModule(): Module

val appModule = module {
    single { DaybookDatabase(get()) }
    single<Clock> { Clock.System }
    single { DayTicker(get(), TimeZone.currentSystemDefault()) }

    single { TaskRepository(get(), get(), get()) }
    single { SettingsRepository(get(), get()) }

    viewModel { get<DayTicker>().let { days -> TasksViewModel(get(), days.days, days.today()) } }
    viewModelOf(::QuickAddViewModel)
    viewModelOf(::SettingsViewModel)
}
