package app.daybook

import androidx.compose.runtime.Composable

/**
 * Tells the platform which theme the app is in, where that changes something outside the
 * app's own drawing: on iPhone, the status bar's ink and the keyboard's colours.
 */
@Composable
internal expect fun SystemAppearance(dark: Boolean)
