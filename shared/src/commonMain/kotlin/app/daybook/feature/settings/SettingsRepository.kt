package app.daybook.feature.settings

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToOneOrNull
import app.daybook.core.AppDispatchers
import app.daybook.db.DaybookDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

enum class ThemePreference(val label: String) { Dark("Dark"), Light("Light"), System("System") }

class SettingsRepository(private val database: DaybookDatabase, private val dispatchers: AppDispatchers) {

    /** Dark is the default: the app is designed dark-first. */
    val theme: Flow<ThemePreference> =
        database.settingQueries.selectValue(KEY_THEME).asFlow().mapToOneOrNull(dispatchers.io)
            .map { stored -> ThemePreference.entries.firstOrNull { it.name == stored } ?: ThemePreference.Dark }

    suspend fun setTheme(theme: ThemePreference) = withContext(dispatchers.io) {
        database.settingQueries.put(KEY_THEME, theme.name)
    }

    private companion object {
        const val KEY_THEME = "theme"
    }
}
