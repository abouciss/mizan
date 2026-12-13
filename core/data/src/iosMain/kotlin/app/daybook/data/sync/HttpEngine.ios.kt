package app.daybook.data.sync

import io.ktor.client.HttpClient
import io.ktor.client.engine.darwin.Darwin

actual fun platformHttpClient(): HttpClient = HttpClient(Darwin)

actual fun platformDeviceName(): String = "MIZAN on iPhone"
