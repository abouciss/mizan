package app.daybook.core

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.daybook.db.DaybookDatabase
import kotlinx.coroutines.Dispatchers
import org.koin.dsl.module
import java.io.File
import java.util.Properties

internal actual fun isApplePlatform(): Boolean =
    System.getProperty("os.name").orEmpty().startsWith("Mac", ignoreCase = true)

actual fun platformModule() = module {
    val file = databaseFile()
    single<SqlDriver> { createDriver(file) }
    single { AppDispatchers(io = Dispatchers.IO) }
    single { StorageInfo(file.absolutePath) }
}

/**
 * Opens the database, creating or migrating the schema as needed (tracked with
 * SQLite's user_version by the driver).
 */
fun createDriver(file: File): SqlDriver {
    file.parentFile?.mkdirs()
    return JdbcSqliteDriver(
        url = "jdbc:sqlite:${file.absolutePath}",
        properties = Properties().apply { put("foreign_keys", "true") },
        schema = DaybookDatabase.Schema,
    )
}

/** Per-OS data directory: XDG on Linux, Application Support on macOS, AppData on Windows. */
private fun databaseFile(): File {
    System.getenv("DAYBOOK_DB")?.let { return File(it) } // Override for development and testing.
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val dir = when {
        os.startsWith("mac") -> File(home, "Library/Application Support/Daybook")
        os.startsWith("windows") -> File(System.getenv("APPDATA") ?: home, "Daybook")
        else -> File(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "daybook")
    }
    return File(dir, "daybook.db")
}
