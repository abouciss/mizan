package app.daybook.data

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.cash.sqldelight.driver.native.wrapConnection
import app.daybook.data.db.DaybookDatabase
import app.daybook.data.sync.installSyncTriggers
import co.touchlab.sqliter.DatabaseConfiguration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import org.koin.dsl.module

actual fun platformDataModule() = module {
    single<SqlDriver> { createDriver() }
    single { AppDispatchers(io = Dispatchers.IO) }
    single { StorageInfo("App container › Library › daybook.db") }
}

private fun createDriver(): SqlDriver {
    val schema = DaybookDatabase.Schema
    return NativeSqliteDriver(
        DatabaseConfiguration(
            name = "daybook.db",
            version = schema.version.toInt(),
            create = { connection -> wrapConnection(connection) { schema.create(it) } },
            upgrade = { connection, old, new -> wrapConnection(connection) { schema.migrate(it, old.toLong(), new.toLong()) } },
            extendedConfig = DatabaseConfiguration.Extended(foreignKeyConstraints = true),
        ),
    ).also(::installSyncTriggers)
}
