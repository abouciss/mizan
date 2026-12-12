package app.daybook.feature.settings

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
import app.daybook.core.StorageInfo
import app.daybook.designsystem.AppShortcuts
import app.daybook.designsystem.Daybook
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.Hairline
import app.daybook.designsystem.ScreenHeader
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.SegmentedControl
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

class SettingsViewModel(private val repository: SettingsRepository, storage: StorageInfo) : ViewModel() {
    val theme: StateFlow<ThemePreference> =
        repository.theme.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePreference.Dark)
    val databaseLocation: String = storage.databaseLocation

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { repository.setTheme(theme) }
    }
}

@Composable
fun SettingsScreen(viewModel: SettingsViewModel = koinViewModel()) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    Column(
        Modifier
            .widthIn(max = Dimension.contentMaxWidth)
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = Spacing.xxl),
    ) {
        ScreenHeader("Settings")
        Hairline()

        SectionHeader("Appearance")
        SettingRow("Theme") {
            SegmentedControl(ThemePreference.entries, theme, viewModel::setTheme, label = { it.label })
        }

        SectionHeader("Data", Modifier.padding(top = Spacing.l))
        SettingRow("Database") {
            SelectionContainer {
                Text(viewModel.databaseLocation, style = Daybook.type.numeric, color = Daybook.colors.textSecondary, maxLines = 2)
            }
        }
        Text(
            "Everything is stored on this device. Copy this file to back it up.",
            Modifier.padding(start = LabelColumn + Spacing.s, bottom = Spacing.s),
            style = Daybook.type.caption,
            color = Daybook.colors.textTertiary,
            maxLines = 2,
        )

        SectionHeader("Keyboard", Modifier.padding(top = Spacing.l))
        AppShortcuts.reference.forEach { (action, keys) ->
            SettingRow(action) { Text(keys, style = Daybook.type.numeric, color = Daybook.colors.textSecondary) }
        }
    }
}

private val LabelColumn = 160.dp

@Composable
private fun SettingRow(label: String, control: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimension.rowHeight + Spacing.xs).padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(LabelColumn), color = Daybook.colors.textSecondary)
        control()
    }
}
