package app.daybook

import androidx.compose.runtime.Composable

/** A desktop window draws its own title bar; nothing outside the app follows the theme. */
@Composable
internal actual fun SystemAppearance(dark: Boolean) = Unit
