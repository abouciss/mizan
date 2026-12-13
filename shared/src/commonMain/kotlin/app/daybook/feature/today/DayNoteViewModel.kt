package app.daybook.feature.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.daybook.domain.DayTicker
import app.daybook.domain.repository.SettingsRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate

/** The journal's note for today: read as the day turns, saved as it is written. */
@OptIn(ExperimentalCoroutinesApi::class)
class DayNoteViewModel(private val settings: SettingsRepository, ticker: DayTicker) : ViewModel() {
    val date: StateFlow<LocalDate> = ticker.minutes.map { it.date }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ticker.today())

    /** Null until the stored note has been read, so typing never races the load. */
    val note: StateFlow<String?> = date.flatMapLatest { settings.dayNote(it) }
        .map<String, String?> { it }
        .catch { emit("") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun save(date: LocalDate, text: String) {
        viewModelScope.launch { settings.setDayNote(date, text) }
    }
}
