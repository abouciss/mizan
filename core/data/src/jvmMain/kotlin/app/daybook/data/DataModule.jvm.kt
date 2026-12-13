package app.daybook.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.daybook.data.db.DaybookDatabase
import app.daybook.data.sync.installSyncTriggers
import kotlinx.coroutines.Dispatchers
import org.koin.dsl.module
import java.io.File
import java.util.Properties

actual fun platformDataModule() = module {
    val file = databaseFile()
    single<SqlDriver> { createDriver(file) }
    single { AppDispatchers(io = Dispatchers.IO) }
    single { StorageInfo(file.absolutePath) }
}

/**
 * Opens the database file, creating the schema or migrating it to the current
 * version (tracked in SQLite's user_version by the driver).
 */
fun createDriver(file: File): SqlDriver {
    file.parentFile?.mkdirs()
    val driver = JdbcSqliteDriver(
        url = "jdbc:sqlite:${file.absolutePath}",
        properties = Properties().apply {
            put("foreign_keys", "true")
            // Waits for another connection's commit instead of failing at once.
            put("busy_timeout", "10000")
        },
        schema = DaybookDatabase.Schema,
    )
    return SerializedWriteDriver(driver).also(::installSyncTriggers)
}

/** An empty in-memory database with the current schema and foreign keys on. For tests. */
fun createInMemoryDriver(): SqlDriver =
    JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        .also { DaybookDatabase.Schema.create(it) }
        .also(::installSyncTriggers)

/** Per-OS data directory: XDG on Linux, Application Support on macOS, AppData on Windows. */
private fun databaseFile(): File {
    System.getenv("DAYBOOK_DB")?.let { return File(it) } // Override for development and testing.
    val home = System.getProperty("user.home")
    val os = System.getProperty("os.name").orEmpty().lowercase()
    val dir = when {
        // The folders keep the app's former name, Daybook, so data from before the rename is found.
        os.startsWith("mac") -> File(home, "Library/Application Support/Daybook")
        os.startsWith("windows") -> File(System.getenv("APPDATA") ?: home, "Daybook")
        else -> File(System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.local/share", "daybook")
    }
    return File(dir, "daybook.db")
}
