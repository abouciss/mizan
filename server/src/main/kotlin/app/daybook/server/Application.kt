package app.daybook.server

import app.daybook.sync.Credentials
import app.daybook.sync.ErrorBody
import app.daybook.sync.PushRequest
import app.daybook.sync.PushResponse
import app.daybook.sync.SyncJson
import app.daybook.sync.SyncLimits
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.bearer
import io.ktor.server.auth.principal
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.application.ApplicationCall
import io.ktor.server.request.contentLength
import io.ktor.server.request.receiveChannel
import io.ktor.utils.io.readRemaining
import kotlinx.io.readByteArray
import kotlinx.serialization.SerializationException
import io.ktor.server.response.respond
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import io.ktor.server.routing.routing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory

/** Everything the HTTP layer needs. Tests build one against a throwaway database. */
class ServerDependencies(val accounts: Accounts, val sync: SyncStore)

fun Application.daybookServer(deps: ServerDependencies) {
    val log = LoggerFactory.getLogger("daybook")
    install(ContentNegotiation) { json(SyncJson) }
    install(CallLogging)
    install(StatusPages) {
        exception<ApiException> { call, e -> call.respond(HttpStatusCode.fromValue(e.status), ErrorBody(e.message ?: "Error")) }
        exception<BadRequestException> { call, _ -> call.respond(HttpStatusCode.BadRequest, ErrorBody("Malformed request.")) }
        exception<Throwable> { call, e ->
            log.error("Unhandled error", e)
            call.respond(HttpStatusCode.InternalServerError, ErrorBody("Server error; try again later."))
        }
    }
    install(Authentication) {
        bearer("session") {
            authenticate { credential -> io { deps.accounts.authenticate(credential.token) } }
        }
    }

    routing {
        get("/health") { call.respond(mapOf("status" to "ok")) }
        route("/v1") {
            post("/auth/register") {
                val c = call.receiveJson<Credentials>(MaxAuthBody)
                call.respond(HttpStatusCode.Created, io { deps.accounts.register(c.email, c.password, c.deviceName) })
            }
            post("/auth/login") {
                val c = call.receiveJson<Credentials>(MaxAuthBody)
                call.respond(io { deps.accounts.login(c.email, c.password, c.deviceName) })
            }
            authenticate("session") {
                post("/auth/logout") {
                    io { deps.accounts.logout(user()) }
                    call.respond(HttpStatusCode.NoContent)
                }
                post("/sync/push") {
                    val request = call.receiveJson<PushRequest>(MaxPushBody)
                    call.respond(PushResponse(io { deps.sync.push(user().userId, request.deviceId, request.mutations) }))
                }
                get("/sync/pull") {
                    val since = call.request.queryParameters["since"]?.toLongOrNull() ?: 0
                    val limit = call.request.queryParameters["limit"]?.toIntOrNull() ?: SyncLimits.DefaultPullPage
                    call.respond(io { deps.sync.pull(user().userId, since, limit) })
                }
            }
        }
    }
}

/** Sign-in bodies are a few hundred bytes; anything far beyond is not a client of ours. */
private const val MaxAuthBody = 16L * 1024

/** A full push (MaxMutationsPerPush records of at most MaxRecordBytes) plus envelope. */
private const val MaxPushBody = SyncLimits.MaxMutationsPerPush.toLong() * SyncLimits.MaxRecordBytes + 1024 * 1024

/**
 * Decodes a JSON body of at most [limit] bytes. call.receive would buffer a body of any
 * size first, which an unauthenticated client could use to exhaust memory. Checks the
 * declared length, then reads at most limit + 1 bytes (which also covers chunked bodies).
 */
private suspend inline fun <reified T> ApplicationCall.receiveJson(limit: Long): T {
    request.contentLength()?.let { if (it > limit) throw ApiException(413, "Request too large.") }
    val bytes = receiveChannel().readRemaining(limit + 1).readByteArray()
    if (bytes.size > limit) throw ApiException(413, "Request too large.")
    return try {
        SyncJson.decodeFromString<T>(bytes.decodeToString())
    } catch (e: SerializationException) {
        throw ApiException(400, "Malformed request.")
    } catch (e: IllegalArgumentException) {
        throw ApiException(400, "Malformed request.")
    }
}

private fun RoutingContext.user(): AuthenticatedUser = call.principal<AuthenticatedUser>() ?: throw ApiException(401, "Sign in again.")

/** JDBC blocks; keep it off the request threads. */
private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

/**
 * Configured by environment: DAYBOOK_DB_URL (jdbc:postgresql://…), DAYBOOK_DB_USER,
 * DAYBOOK_DB_PASSWORD, PORT (default 8080). Serve it behind TLS.
 */
fun main() {
    val env = System.getenv()
    val source = dataSource(
        DatabaseConfig(
            url = env["DAYBOOK_DB_URL"] ?: "jdbc:postgresql://localhost:5432/daybook",
            user = env["DAYBOOK_DB_USER"] ?: "daybook",
            password = env["DAYBOOK_DB_PASSWORD"] ?: "",
        ),
    )
    migrate(source)
    val deps = ServerDependencies(Accounts(source), SyncStore(source))
    embeddedServer(Netty, port = env["PORT"]?.toIntOrNull() ?: 8080) { daybookServer(deps) }.start(wait = true)
}
