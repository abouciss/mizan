package app.daybook.server

import app.daybook.sync.Credentials
import app.daybook.sync.Mutation
import app.daybook.sync.MutationStatus
import app.daybook.sync.PushResponse
import io.ktor.client.call.body
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AuthTest {
    @Test fun registerLoginAndLogout() = serverTest { client ->
        val session = client.register()
        assertEquals("ada@example.com", session.email)
        assertEquals(HttpStatusCode.OK, client.get("/v1/sync/pull") { bearerAuth(session.token) }.status)

        suspend fun login(password: String) = client.post("/v1/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(Credentials(" ADA@example.com ", password))
        }
        assertEquals(HttpStatusCode.Unauthorized, login("wrong password").status)
        val second = login("correct horse").body<app.daybook.sync.Session>()
        assertEquals(session.userId, second.userId)

        assertEquals(HttpStatusCode.NoContent, client.post("/v1/auth/logout") { bearerAuth(session.token) }.status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/sync/pull") { bearerAuth(session.token) }.status)
        assertEquals(HttpStatusCode.OK, client.get("/v1/sync/pull") { bearerAuth(second.token) }.status, "other sessions stay signed in")
    }

    @Test fun registrationIsChecked() = serverTest { client ->
        client.register()
        suspend fun register(email: String, password: String) = client.post("/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(Credentials(email, password))
        }.status
        assertEquals(HttpStatusCode.Conflict, register("Ada@Example.com", "another password"))
        assertEquals(HttpStatusCode.BadRequest, register("grace@example.com", "short"))
        assertEquals(HttpStatusCode.BadRequest, register("not-an-email", "long enough"))
    }

    @Test fun syncNeedsAValidUnexpiredSession() = serverTest { client ->
        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/sync/pull").status)
        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/sync/pull") { bearerAuth("made-up") }.status)
        val session = client.register()
        TestDatabase.source.transaction { it.update("UPDATE sessions SET expires_at = now() - interval '1 minute'") }
        assertEquals(HttpStatusCode.Unauthorized, client.get("/v1/sync/pull") { bearerAuth(session.token) }.status)
    }

    @Test fun oversizedBodiesAreRefusedBeforeBeingRead() = serverTest { client ->
        val huge = "x".repeat(40 * 1024 * 1024)
        val response = client.post("/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody("""{"email":"ada@example.com","password":"$huge"}""")
        }
        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
        val long = client.post("/v1/auth/register") {
            contentType(ContentType.Application.Json)
            setBody(Credentials("ada@example.com", "x".repeat(2_000)))
        }
        assertEquals(HttpStatusCode.BadRequest, long.status, "passwords have a sane maximum")
    }

    @Test fun malformedRequestsAreRejectedPlainly() = serverTest { client ->
        val session = client.register()
        val response = client.post("/v1/sync/push") {
            bearerAuth(session.token)
            contentType(ContentType.Application.Json)
            setBody("{not json")
        }
        assertEquals(HttpStatusCode.BadRequest, response.status)
    }
}

class SyncProtocolTest {
    @Test fun writesGetVersionsAndSequenceNumbers() = serverTest { client ->
        val s = client.register()
        assertEquals(MutationStatus.Applied to 1L, client.push(s, put("m1", "c1", "Algebra", 0)).results.single().let { it.status to it.version })
        assertEquals(2L, client.push(s, put("m2", "c1", "Linear algebra", 1)).results.single().version)

        val all = client.pull(s)
        assertEquals(listOf(2L), all.changes.map { it.version }, "history keeps the latest state of each record")
        assertEquals("Linear algebra", (all.changes.single().data!!["name"] as JsonPrimitive).content)
        assertEquals(2L, all.cursor)
        assertTrue(client.pull(s, since = 2).changes.isEmpty())
    }

    @Test fun aStaleBaseIsAConflictCarryingTheCurrentRecord() = serverTest { client ->
        val s = client.register()
        client.push(s, put("m1", "c1", "Algebra", 0))
        client.push(s, put("m2", "c1", "Algebra II", 1))
        val r = client.push(s, put("m3", "c1", "Algebra 101", 1)).results.single()
        assertEquals(MutationStatus.Conflict, r.status)
        assertEquals(2L, r.current!!.version)
        assertEquals("Algebra II", (r.current!!.data!!["name"] as JsonPrimitive).content)
        // Conflicts aren't remembered: the same mutation retried on the right base applies.
        assertEquals(MutationStatus.Applied, client.push(s, put("m3", "c1", "Algebra 101", 2)).results.single().status)
    }

    @Test fun aRepeatedRequestIsAppliedOnce() = serverTest { client ->
        val s = client.register()
        val m = put("m1", "c1", "Algebra", 0)
        assertEquals(MutationStatus.Applied, client.push(s, m).results.single().status)
        val again = client.push(s, m).results.single()
        assertEquals(MutationStatus.Duplicate to 1L, again.status to again.version)
        assertEquals(1L, client.pull(s).cursor, "no second write, no new sequence number")
    }

    @Test fun concurrentDuplicatesAreAppliedExactlyOnce() = serverTest { client ->
        val s = client.register()
        val m = put("m1", "c1", "Algebra", 0)
        val results = coroutineScope { (1..20).map { async(Dispatchers.IO) { client.push(s, m).results.single() } }.awaitAll() }
        assertEquals(1, results.count { it.status == MutationStatus.Applied })
        assertEquals(19, results.count { it.status == MutationStatus.Duplicate })
        assertTrue(results.all { it.version == 1L })
        assertEquals(1, client.pull(s).changes.size)
    }

    @Test fun concurrentEditsOnTheSameBaseLetExactlyOneWin() = serverTest { client ->
        val s = client.register()
        client.push(s, put("m0", "c1", "Algebra", 0))
        val results = coroutineScope {
            (1..10).map { i -> async(Dispatchers.IO) { client.push(s, put("m$i", "c1", "Name $i", 1), device = "d$i").results.single() } }.awaitAll()
        }
        val winner = results.single { it.status == MutationStatus.Applied }
        assertEquals(2L, winner.version)
        val losers = results.filter { it.status == MutationStatus.Conflict }
        assertEquals(9, losers.size)
        assertTrue(losers.all { it.current!!.version == 2L })
    }

    @Test fun identicalWritesDontConflict() = serverTest { client ->
        val s = client.register()
        client.push(s, put("a", "c1", "Algebra", 0))
        // Another device wrote the very same thing without having seen it (a derived id).
        val r = client.push(s, put("b", "c1", "Algebra", 0), device = "d2").results.single()
        assertEquals(MutationStatus.Applied to 1L, r.status to r.version)
    }

    @Test fun deletionsLeaveTombstonesThatCanBeOverruled() = serverTest { client ->
        val s = client.register()
        client.push(s, put("m1", "c1", "Algebra", 0))
        assertEquals(2L, client.push(s, delete("m2", "c1", 1)).results.single().version)
        val tombstone = client.pull(s).changes.single()
        assertTrue(tombstone.deleted)
        assertNull(tombstone.data)

        // A device that edited it offline is told it was deleted...
        val stale = client.push(s, put("m3", "c1", "Algebra (edited)", 1), device = "d2").results.single()
        assertEquals(MutationStatus.Conflict, stale.status)
        assertTrue(stale.current!!.deleted)
        // ...and may bring it back on top of the tombstone (edits beat deletions).
        assertEquals(3L, client.push(s, put("m4", "c1", "Algebra (edited)", 2), device = "d2").results.single().version)
        assertEquals(false, client.pull(s, since = 2).changes.single().deleted)
        // Deleting what's already deleted is not a conflict.
        client.push(s, delete("m5", "c1", 3))
        assertEquals(MutationStatus.Applied, client.push(s, delete("m6", "c1", 1)).results.single().status)
    }

    @Test fun pullPagesThroughHistoryInOrder() = serverTest { client ->
        val s = client.register()
        client.push(s, *(1..25).map { put("m$it", "c$it", "Course $it", 0) }.toTypedArray())
        val pages = generateSequence(client.pull(s, 0, 10)) { prev -> if (prev.hasMore) kotlinx.coroutines.runBlocking { client.pull(s, prev.cursor, 10) } else null }.toList()
        assertEquals(listOf(10, 10, 5), pages.map { it.changes.size })
        assertEquals((1L..25L).toList(), pages.flatMap { it.changes }.map { it.seq })
    }

    @Test fun concurrentPushesNeverLeaveGapsInTheHistory() = serverTest { client ->
        val s = client.register()
        coroutineScope {
            (1..30).map { i -> async(Dispatchers.IO) { client.push(s, put("m$i", "c$i", "Course $i", 0), device = "d${i % 4}") } }.awaitAll()
        }
        val seqs = client.pull(s, 0, 1000).changes.map { it.seq }
        assertEquals((1L..30L).toList(), seqs)
    }

    @Test fun accountsAreIsolated() = serverTest { client ->
        val ada = client.register("ada@example.com")
        val grace = client.register("grace@example.com")
        client.push(ada, put("m1", "c1", "Algebra", 0))
        assertTrue(client.pull(grace).changes.isEmpty())
        // The same mutation id and record id in another account are unrelated.
        assertEquals(MutationStatus.Applied to 1L, client.push(grace, put("m1", "c1", "History", 0)).results.single().let { it.status to it.version })
        assertEquals("Algebra", (client.pull(ada).changes.single().data!!["name"] as JsonPrimitive).content)
    }

    @Test fun invalidChangesAreRejectedWithoutBlockingTheRest() = serverTest { client ->
        val s = client.register()
        val results = client.push(
            s,
            Mutation("a", "spaceship", "x", 0, deleted = false, data = JsonObject(mapOf("id" to JsonPrimitive("x")))),
            put("b", "c1", "Algebra", 0).copy(id = "c2"), // key column doesn't match the id
            Mutation("c", "setting", "theme", 0, deleted = false, data = JsonObject(mapOf("key" to JsonPrimitive("theme"), "value" to JsonPrimitive("Dark")))),
            Mutation("d", "course", "c3", 0, deleted = true, data = course("c3", "x")),
            put("e", "c4", "History", 0),
        ).results
        assertEquals(listOf(MutationStatus.Rejected, MutationStatus.Rejected, MutationStatus.Rejected, MutationStatus.Rejected, MutationStatus.Applied), results.map { it.status })
    }

    @Test fun aCursorFromTheFutureAsksForAResync() = serverTest { client ->
        val s = client.register()
        assertEquals(HttpStatusCode.Conflict, client.get("/v1/sync/pull?since=99") { bearerAuth(s.token) }.status)
    }

    @Test fun oversizedPushesAreRefused() = serverTest { client ->
        val s = client.register()
        val response = client.pushRaw(s, *(1..501).map { put("m$it", "c$it", "x", 0) }.toTypedArray())
        assertEquals(HttpStatusCode.PayloadTooLarge, response.status)
    }

    @Suppress("unused")
    private fun PushResponse.statuses() = results.map { it.status }
}
