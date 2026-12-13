package app.daybook.designsystem

internal actual fun isApplePlatform(): Boolean =
    System.getProperty("os.name").orEmpty().startsWith("Mac", ignoreCase = true)
