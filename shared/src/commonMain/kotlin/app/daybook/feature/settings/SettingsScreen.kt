package app.daybook.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.daybook.data.StorageInfo
import app.daybook.domain.repository.SettingsRepository
import app.daybook.domain.repository.ThemePreference
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.SegmentedControl
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.domain.repository.CourseRepository
import app.daybook.feature.courses.courseColorSlots
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/** Appearance and storage: the theme, each course's colour, and where the data lives. */
class SettingsViewModel(private val repository: SettingsRepository, courses: CourseRepository, storage: StorageInfo) : ViewModel() {
    val theme: StateFlow<ThemePreference> =
        repository.theme.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePreference.Dark)
    val courseColors: StateFlow<Map<String, Int>> = courses.observeAll()
        .map(::courseColorSlots)
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val databaseLocation: String = storage.databaseLocation

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { repository.setTheme(theme) }
    }
}

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = koinViewModel(), syncViewModel: SyncSettingsViewModel = koinViewModel()) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    // The Box lets the column stop at the reading width; a screen's root is given the whole window.
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .widthIn(max = Dimension.contentMaxWidth)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.xl),
        ) {
            ScreenHeader("Settings")
            Hairline()

            SectionHeader("Appearance", inset = false)
            SettingRow("Theme") {
                SegmentedControl(ThemePreference.entries, theme, viewModel::setTheme, label = { it.label })
            }

            SyncSection(syncViewModel, LabelColumn)

            SectionHeader("Data", Modifier.padding(top = Spacing.l), inset = false)
            SettingRow("Database") {
                SelectionContainer {
                    Text(viewModel.databaseLocation, style = Daybook.type.numeric, color = Daybook.colors.textSecondary, maxLines = 2)
                }
            }
            Text(
                "Copy this file to back up everything.",
                Modifier.padding(start = LabelColumn + Spacing.s, bottom = Spacing.s),
                style = Daybook.type.caption,
                color = Daybook.colors.textTertiary,
                maxLines = 2,
            )

            SectionHeader("Keyboard", Modifier.padding(top = Spacing.l), inset = false)
            AppShortcuts.reference.forEach { (action, keys) ->
                SettingRow(action) { Text(keys, style = Daybook.type.numeric, color = Daybook.colors.textSecondary) }
            }
        }
    }
}

private val LabelColumn = 184.dp

@Composable
private fun SettingRow(label: String, control: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimension.rowHeight).padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(LabelColumn), color = Daybook.colors.textSecondary)
        control()
    }
}
