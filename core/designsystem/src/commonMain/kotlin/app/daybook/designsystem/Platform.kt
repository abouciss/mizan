package app.daybook.designsystem

/** Platform facts the UI needs. */
object Platform {
    /** True on macOS and iOS: shortcuts use Cmd and are displayed with symbols. */
    val isApple: Boolean = isApplePlatform()
}

internal expect fun isApplePlatform(): Boolean
