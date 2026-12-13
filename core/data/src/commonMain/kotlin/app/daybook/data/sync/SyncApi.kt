package app.daybook.data.sync

import app.daybook.sync.Credentials
import app.daybook.sync.ErrorBody
import app.daybook.sync.PullResponse
import app.daybook.sync.PushRequest
import app.daybook.sync.PushResponse
import app.daybook.sync.Session
import app.daybook.sync.SyncJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException

/** Why a sync call failed, by what the client should do about it. */
sealed class SyncException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    /** No connection, a timeout, or a server error: try again later. */
    class Transient(message: String, cause: Throwable? = null) : SyncException(message, cause)

    /** The session is gone: sign in again. */
    class Unauthorized(message: String) : SyncException(message)

    /** The server can't continue from this device's cursor: start over. */
    class ResyncRequired : SyncException("The server asked for a full resync.")

    /** The request itself is wrong (bad password, taken email); retrying won't help. */
    class Refused(message: String) : SyncException(message)
}

/** The server, as the sync client needs it. Tests put fault-injecting versions in between. */
interface SyncApi {
    suspend fun register(server: String, credentials: Credentials): Session
    suspend fun login(server: String, credentials: Credentials): Session
    suspend fun logout(server: String, token: String)
    suspend fun push(server: String, token: String, request: PushRequest): PushResponse
    suspend fun pull(server: String, token: String, since: Long, limit: Int): PullResponse
}

fun syncHttpClient(base: HttpClient = HttpClient()): HttpClient = base.config {
    install(ContentNegotiation) { json(SyncJson) }
    install(HttpTimeout) {
        connectTimeoutMillis = 15_000
        requestTimeoutMillis = 60_000
    }
    expectSuccess = false
}

class KtorSyncApi(private val client: HttpClient) : SyncApi {
    override suspend fun register(server: String, credentials: Credentials): Session =
        call(signingIn = true) { client.post(url(server, "/v1/auth/register")) { json(credentials) } }.body()

    override suspend fun login(server: String, credentials: Credentials): Session =
        call(signingIn = true) { client.post(url(server, "/v1/auth/login")) { json(credentials) } }.body()

    override suspend fun logout(server: String, token: String) {
        call { client.post(url(server, "/v1/auth/logout")) { bearerAuth(token) } }
    }

    override suspend fun push(server: String, token: String, request: PushRequest): PushResponse =
        call { client.post(url(server, "/v1/sync/push")) { bearerAuth(token); json(request) } }.body()

    override suspend fun pull(server: String, token: String, since: Long, limit: Int): PullResponse =
        call { client.get(url(server, "/v1/sync/pull?since=$since&limit=$limit")) { bearerAuth(token) } }.body()

    private inline fun <reified T : Any> io.ktor.client.request.HttpRequestBuilder.json(body: T) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    /** [signingIn]: a 401 means wrong credentials, not an expired session. */
    private suspend fun call(signingIn: Boolean = false, request: suspend () -> HttpResponse): HttpResponse {
        val response = try {
            request()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw SyncException.Transient("Can't reach the server.", e)
        }
        if (response.status.isSuccess()) return response
        val message = runCatching { response.body<ErrorBody>().error }.getOrNull() ?: response.status.description
        throw when {
            response.status.value == 401 && !signingIn -> SyncException.Unauthorized(message)
            response.status.value == 409 && message == "resync_required" -> SyncException.ResyncRequired()
            response.status.value in 400..499 && response.status.value != 408 && response.status.value != 429 -> SyncException.Refused(message)
            else -> SyncException.Transient("The server had a problem (${response.status.value}).")
        }
    }

    private fun url(server: String, path: String) = server.trimEnd('/') + path
}

/** The platform's HTTP engine: CIO on the JVM, NSURLSession on iOS. */
expect fun platformHttpClient(): HttpClient

/** Shown in the server's session list. */
expect fun platformDeviceName(): String
