package app.daybook.server

import app.daybook.sync.Credentials
import app.daybook.sync.Mutation
import app.daybook.sync.PullResponse
import app.daybook.sync.PushRequest
import app.daybook.sync.PushResponse
import app.daybook.sync.Session
import app.daybook.sync.SyncJson
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.testcontainers.postgresql.PostgreSQLContainer

/** One PostgreSQL container for the whole test run, emptied before each test. */
object TestDatabase {
    private val container by lazy { PostgreSQLContainer("postgres:17-alpine").apply { start() } }
    val source by lazy {
        dataSource(DatabaseConfig(container.jdbcUrl, container.username, container.password, maxPoolSize = 30)).also { migrate(it) }
    }

    fun reset() = source.transaction { it.update("TRUNCATE users, sessions, records, mutations CASCADE") }
}

/** Fast password hashing: the cost factor is a production setting, not under test. */
fun testDependencies() = ServerDependencies(Accounts(TestDatabase.source, iterations = 1_000), SyncStore(TestDatabase.source))

fun serverTest(block: suspend ApplicationTestBuilder.(HttpClient) -> Unit) = testApplication {
    TestDatabase.reset()
    application { daybookServer(testDependencies()) }
    val client = createClient { install(ContentNegotiation) { json(SyncJson) } }
    block(client)
}

suspend fun HttpClient.register(email: String = "ada@example.com", password: String = "correct horse"): Session =
    post("/v1/auth/register") {
        contentType(ContentType.Application.Json)
        setBody(Credentials(email, password, "test"))
    }.body()

suspend fun HttpClient.pushRaw(session: Session, vararg mutations: Mutation, device: String = "d1") =
    post("/v1/sync/push") {
        bearerAuth(session.token)
        contentType(ContentType.Application.Json)
        setBody(PushRequest(device, mutations.toList()))
    }

suspend fun HttpClient.push(session: Session, vararg mutations: Mutation, device: String = "d1"): PushResponse =
    pushRaw(session, *mutations, device = device).body()

suspend fun HttpClient.pull(session: Session, since: Long = 0, limit: Int = 500): PullResponse =
    get("/v1/sync/pull?since=$since&limit=$limit") { bearerAuth(session.token) }.body()

fun course(id: String, name: String) = JsonObject(
    mapOf("id" to JsonPrimitive(id), "name" to JsonPrimitive(name), "archived" to JsonPrimitive(0), "created_at" to JsonPrimitive(1), "updated_at" to JsonPrimitive(1)),
)

fun put(mutationId: String, id: String, name: String, base: Long) = Mutation(mutationId, "course", id, base, deleted = false, data = course(id, name))
fun delete(mutationId: String, id: String, base: Long) = Mutation(mutationId, "course", id, base, deleted = true)
