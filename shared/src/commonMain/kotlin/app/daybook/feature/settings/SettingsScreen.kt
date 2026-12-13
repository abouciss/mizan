package app.daybook.feature.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import app.daybook.designsystem.TextField
import app.daybook.designsystem.VerticalHairline
import app.daybook.designsystem.VerticalTab
import app.daybook.designsystem.VerticalTabHeading
import kotlinx.coroutines.flow.MutableStateFlow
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
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Dimension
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
import app.daybook.designsystem.DockSpacer
import app.daybook.designsystem.MizanIcon
import app.daybook.designsystem.RoundButton
import androidx.compose.ui.text.input.KeyboardCapitalization
import app.daybook.designsystem.LocalTouch

/** Appearance, profile and storage: the theme, the name greetings use, each course's colour, and where the data lives. */
class SettingsViewModel(private val repository: SettingsRepository, courses: CourseRepository, storage: StorageInfo) : ViewModel() {
    val theme: StateFlow<ThemePreference> =
        repository.theme.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePreference.Dark)
    val displayName: StateFlow<String?> = repository.displayName.map<String, String?> { it }
        .catch { emit("") }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val courseColors: StateFlow<Map<String, Int>> = courses.observeAll()
        .map(::courseColorSlots)
        .catch { emit(emptyMap()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())
    val databaseLocation: String = storage.databaseLocation

    /** Which page of Settings is open; kept while the app runs. */
    val page = MutableStateFlow(SettingsPage.General)

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { repository.setTheme(theme) }
    }

    fun setDisplayName(name: String) {
        viewModelScope.launch { repository.setDisplayName(name) }
    }
}

enum class SettingsPage(val label: String) { General("General"), Sync("Sync"), Keyboard("Keyboard"), Insights("Insights"), About("About") }

@Composable
fun SettingsScreen(
    /** On a phone, where Settings isn't on the dock: back to Today. */
    onBack: () -> Unit = {},
    viewModel: SettingsViewModel = koinViewModel(),
    syncViewModel: SyncSettingsViewModel = koinViewModel(),
) {
    val theme by viewModel.theme.collectAsStateWithLifecycle()
    val page by viewModel.page.collectAsStateWithLifecycle()
    BoxWithConstraints(Modifier.fillMaxSize()) {
    // On a phone the pages are a row of words above the page instead of tabs beside it.
    val phone = maxWidth < Dimension.phoneMaxWidth
    Row(Modifier.fillMaxSize()) {
        if (!phone) {
            // The pages of Settings as vertical tabs; Insights is a page of its own.
            Column(Modifier.width(184.dp).fillMaxHeight().padding(start = Spacing.m, end = Spacing.s, top = Spacing.xl)) {
                SettingsPage.entries.forEach { p ->
                    if (p == SettingsPage.Insights) VerticalTabHeading("Your work")
                    if (p == SettingsPage.About) VerticalTabHeading("MIZAN")
                    VerticalTab(p.label, selected = page == p, onClick = { viewModel.page.value = p })
                }
            }
            VerticalHairline()
        }
        // The page stops at the reading width and stands on the window's central axis.
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = Dimension.contentMaxWidth)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = if (phone) Spacing.l else Spacing.xl)
                    .padding(bottom = Spacing.xl),
            ) {
                ScreenHeader(
                    if (page == SettingsPage.General || phone) "Settings" else "Settings · ${page.label}",
                    navigation = if (phone) ({ RoundButton(MizanIcon.Back, "Back to Today", onBack) }) else null,
                )
                if (phone) {
                    // No keyboard on a phone, so no shortcuts page.
                    SegmentedControl(SettingsPage.entries - SettingsPage.Keyboard, page, { viewModel.page.value = it }, label = { it.label }, fill = true)
                }
                when (page) {
                    SettingsPage.General -> GeneralPage(viewModel, theme)
                    SettingsPage.Sync -> SyncSection(syncViewModel, LabelColumn)
                    SettingsPage.Keyboard -> {
                        SectionHeader("Keyboard", inset = false)
                        AppShortcuts.reference.forEach { (action, keys) ->
                            SettingRow(action) { Text(keys, style = Mizan.type.numeric, color = Mizan.colors.textSecondary) }
                        }
                    }
                    SettingsPage.Insights -> InsightsPage()
                    SettingsPage.About -> AboutPage()
                }
                if (phone) DockSpacer()
            }
        }
    }
    }
}

@Composable
private fun GeneralPage(viewModel: SettingsViewModel, theme: ThemePreference) {
    val stored by viewModel.displayName.collectAsStateWithLifecycle()
    SectionHeader("You", inset = false)
    SettingRow("Name") {
        // Shown once the stored name has been read, so typing never races the load.
        stored?.let { name ->
            var value by remember(name) { mutableStateOf(TextFieldValue(name, TextRange(name.length))) }
            var focused by remember { mutableStateOf(false) }
            TextField(
                value = value,
                onValueChange = { value = it },
                placeholder = "What Today greets you as",
                onSubmit = { viewModel.setDisplayName(value.text) },
                capitalization = KeyboardCapitalization.Words,
                modifier = (if (LocalTouch.current) Modifier.fillMaxWidth() else Modifier.width(280.dp)).onFocusChanged {
                    if (focused && !it.isFocused) viewModel.setDisplayName(value.text)
                    focused = it.isFocused
                },
            )
        }
    }

    SectionHeader("Appearance", Modifier.padding(top = Spacing.l), inset = false)
    SettingRow("Theme") {
        SegmentedControl(ThemePreference.entries, theme, viewModel::setTheme, label = { it.label }, fill = LocalTouch.current)
    }

    SectionHeader("Data", Modifier.padding(top = Spacing.l), inset = false)
    SettingRow("Database") {
        SelectionContainer {
            Text(viewModel.databaseLocation, style = Mizan.type.numeric, color = Mizan.colors.textSecondary, maxLines = 2)
        }
    }
    Text(
        "Copy this file to back up everything.",
        Modifier.padding(start = if (LocalTouch.current) Spacing.xs else LabelColumn + Spacing.s, bottom = Spacing.s),
        style = Mizan.type.caption,
        color = Mizan.colors.textTertiary,
        maxLines = 2,
    )
}

private val LabelColumn = 184.dp

@Composable
private fun SettingRow(label: String, control: @Composable () -> Unit) {
    if (LocalTouch.current) {
        // A phone has no room for a label column: the label over its control, which takes the width.
        Column(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
            Text(label, Modifier.padding(start = Spacing.xs, bottom = Spacing.xs), style = Mizan.type.caption, color = Mizan.colors.textSecondary)
            control()
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimension.rowHeight).padding(horizontal = Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(LabelColumn), color = Mizan.colors.textSecondary)
        control()
    }
}
