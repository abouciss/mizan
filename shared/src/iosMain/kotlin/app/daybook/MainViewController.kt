package app.daybook

import androidx.compose.ui.window.ComposeUIViewController
import app.daybook.di.initKoin

/**
 * Entry point for the iOS host app (built on macOS; see the iOS milestone).
 * The Swift side calls `MainViewControllerKt.doInitKoin()` once at launch.
 */
fun MainViewController() = ComposeUIViewController { App(splash = true) }

fun doInitKoin() {
    initKoin()
}
