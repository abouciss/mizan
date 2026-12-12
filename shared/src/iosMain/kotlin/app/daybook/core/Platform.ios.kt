package app.daybook.core

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.native.NativeSqliteDriver
import app.daybook.db.DaybookDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import org.koin.dsl.module

internal actual fun isApplePlatform(): Boolean = true

actual fun platformModule() = module {
    single<SqlDriver> { NativeSqliteDriver(DaybookDatabase.Schema, "daybook.db") }
    single { AppDispatchers(io = Dispatchers.IO) }
    single { StorageInfo("App container › Library › daybook.db") }
}
