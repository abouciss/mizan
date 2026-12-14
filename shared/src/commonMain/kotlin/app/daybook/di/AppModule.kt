package app.daybook.di

import app.daybook.domain.repository.SettingsRepository
import app.daybook.feature.settings.InsightsViewModel
import app.daybook.data.dataModules
import app.daybook.domain.DayTicker
import app.daybook.feature.calendar.CalendarViewModel
import app.daybook.feature.courses.CoursesViewModel
import app.daybook.feature.plan.PlanViewModel
import app.daybook.feature.plan.StudyPlanSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import app.daybook.feature.settings.SettingsViewModel
import app.daybook.feature.settings.SyncSettingsViewModel
import app.daybook.data.sync.SyncController
import app.daybook.feature.tasks.QuickAddViewModel
import app.daybook.feature.tasks.TasksViewModel
import app.daybook.feature.today.TodayViewModel
import app.daybook.feature.today.DayNoteViewModel
import app.daybook.navigation.CalendarRequests
import app.daybook.feature.timer.TimerController
import app.daybook.feature.importing.ImportViewModel
import org.koin.core.context.startKoin
import org.koin.core.module.Module
import org.koin.core.module.dsl.viewModel
import org.koin.core.module.dsl.viewModelOf
import org.koin.dsl.module

/** ViewModels and presentation-level services. Repositories come from the data layer as interfaces. */
val presentationModule = module {
    single { DayTicker(get(), get()) }
    // Lives as long as the app: Plan and Today share one plan, made only while one of them is open.
    single {
        val ticker = get<DayTicker>()
        StudyPlanSource(get(), get(), get(), get(), get(), get(), ticker.minutes, ticker.now(), CoroutineScope(SupervisorJob() + Dispatchers.Default))
    }

    viewModel { get<DayTicker>().let { ticker -> TasksViewModel(get(), get(), ticker.minutes, ticker.now()) } }
    viewModel {
        val ticker = get<DayTicker>()
        TodayViewModel(get(), get(), get(), get(), ticker.minutes, ticker.now(), get<StudyPlanSource>().content, get<SettingsRepository>().displayName, ticker::startOf)
    }
    viewModel {
        val ticker = get<DayTicker>()
        CalendarViewModel(get(), get(), get(), get(), ticker.minutes, ticker.now(), get())
    }
    viewModel {
        val ticker = get<DayTicker>()
        PlanViewModel(get(), get(), get(), get(), get(), get(), ticker.minutes, ticker.now())
    }
    viewModel {
        val ticker = get<DayTicker>()
        CoursesViewModel(get(), get(), get(), get(), get(), get(), ticker.minutes, ticker.now())
    }
    viewModelOf(::QuickAddViewModel)
    viewModelOf(::SettingsViewModel)
    viewModel {
        val ticker = get<DayTicker>()
        InsightsViewModel(get(), get(), get(), ticker.minutes, ticker::startOf, ticker::dateOf)
    }
    viewModelOf(::SyncSettingsViewModel)
    viewModelOf(::DayNoteViewModel)
    viewModelOf(::ImportViewModel)
    // Lets the journal open the Calendar on a day; one for the app's lifetime.
    single { CalendarRequests() }
    // The study timer outlives every screen: one for the app, kept on the device between launches.
    single { TimerController(get(), get(), get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Default)) }
}

/** Every module the app needs, in one list so entry points and the DI test agree. */
fun appModules(): List<Module> = dataModules() + presentationModule

/** Called once by each platform entry point before any UI is shown. */
fun initKoin() {
    val koin = startKoin { modules(appModules()) }.koin
    koin.get<SyncController>().start() // background sync; does nothing until signed in
}
