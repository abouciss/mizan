package app.daybook.data

import app.daybook.domain.repository.CalendarFeeds
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.CancellationException

/** Fetches a calendar feed with a plain GET: no cookies, no account, nothing sent about the user. */
class KtorCalendarFeeds(base: HttpClient) : CalendarFeeds {
    private val client = base.config {
        install(HttpTimeout) {
            connectTimeoutMillis = 15_000
            requestTimeoutMillis = 30_000
        }
        expectSuccess = false
        followRedirects = true
    }

    override suspend fun download(url: String): String {
        val address = normalize(url)
        val response = try {
            client.get(address)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw IllegalArgumentException("Couldn't reach that link. Check it, and that you're online.")
        }
        require(response.status.isSuccess()) { "That link answered ${response.status.value}. Check it's the calendar's own link." }
        val text = response.bodyAsText()
        require(text.length <= MAX_CHARS) { "That calendar is too large to import." }
        require(text.contains("BEGIN:VCALENDAR", ignoreCase = true)) { "That link isn't a calendar. Look for an iCal or .ics link." }
        return text
    }

    companion object {
        private const val MAX_CHARS = 8_000_000

        /** webcal:// is https with a different name; anything without a scheme gets https. */
        fun normalize(url: String): String {
            val trimmed = url.trim()
            require(trimmed.isNotEmpty()) { "Paste the calendar's link first." }
            return when {
                trimmed.startsWith("webcal://", ignoreCase = true) -> "https://" + trimmed.substring(9)
                trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true) -> trimmed
                "://" in trimmed -> throw IllegalArgumentException("Use an https or webcal link.")
                else -> "https://$trimmed"
            }
        }
    }
}
