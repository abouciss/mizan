package app.daybook

import androidx.compose.ui.window.ComposeUIViewController
import app.daybook.core.appModule
import app.daybook.core.platformModule
import org.koin.core.context.startKoin

/** Entry point for the iOS host app (built on macOS; see the iOS milestone). */
fun MainViewController() = ComposeUIViewController { App() }

fun initKoin() {
    startKoin { modules(platformModule(), appModule) }
}
