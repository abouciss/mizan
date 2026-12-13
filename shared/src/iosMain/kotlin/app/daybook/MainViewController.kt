package app.daybook

import androidx.compose.ui.uikit.OnFocusBehavior
import androidx.compose.ui.window.ComposeUIViewController
import app.daybook.di.initKoin

/**
 * Entry point for the iOS host app. The Swift side calls `MainViewControllerKt.doInitKoin()`
 * once at launch.
 *
 * Focus moves nothing: by default Compose slides the whole view up to show a focused field
 * above the keyboard, which fights the app's own handling (the page ends at the keyboard's
 * top; see Keyboard.kt in the design system) and made screens jump twice.
 */
fun MainViewController() = ComposeUIViewController(configure = { onFocusBehavior = OnFocusBehavior.DoNothing }) { App(splash = true) }

fun doInitKoin() {
    initKoin()
}
