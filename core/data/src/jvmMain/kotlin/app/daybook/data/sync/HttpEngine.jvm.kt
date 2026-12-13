package app.daybook.data.sync

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO

actual fun platformHttpClient(): HttpClient = HttpClient(CIO)

actual fun platformDeviceName(): String =
    "MIZAN on " + (System.getProperty("os.name") ?: "desktop")
