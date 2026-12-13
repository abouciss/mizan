package app.daybook.data

import app.daybook.data.db.DaybookDatabase
import app.daybook.data.sync.SyncApi
import app.daybook.data.sync.SyncController
import app.daybook.data.sync.SyncEngine
import app.daybook.data.sync.SyncException
import app.daybook.domain.repository.SyncStatus
import app.daybook.sync.Credentials
import app.daybook.sync.MutationResult
import app.daybook.sync.MutationStatus
import app.daybook.sync.PullResponse
import app.daybook.sync.PushRequest
import app.daybook.sync.PushResponse
import app.daybook.sync.Session
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.seconds

/** The status the Settings screen shows, through the real engine and scheduler. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncAccountStatusTest {
    private class FakeServer : SyncApi {
        var revoked = false
        override suspend fun register(server: String, credentials: Credentials) = login(server, credentials)
        override suspend fun login(server: String, credentials: Credentials) = Session("token", "user-1", credentials.email)
        override suspend fun logout(server: String, token: String) {}
        override suspend fun push(server: String, token: String, request: PushRequest): PushResponse {
            if (revoked) throw SyncException.Unauthorized("Sign in again.")
            return PushResponse(request.mutations.map { MutationResult(it.mutationId, MutationStatus.Applied, version = 1) })
        }
        override suspend fun pull(server: String, token: String, since: Long, limit: Int): PullResponse {
            if (revoked) throw SyncException.Unauthorized("Sign in again.")
            return PullResponse(emptyList(), since, hasMore = false)
        }
    }

    private val driver = createInMemoryDriver()
    private val db = DaybookDatabase(driver)
    private val server = FakeServer()
    private val clock = FakeClock()

    @Test fun signingOutReadsAsOffNotAsAnEndedSession() = runTest {
        val sync = SyncController(SyncEngine(db, driver, server, clock, testDispatchers), db, driver, testDispatchers, clock, backgroundScope)
        sync.start()
        sync.signIn("https://sync.example.com", "ada@example.com", "secret pw", createAccount = false)
        runCurrent()
        assertIs<SyncStatus.Synced>(sync.status.value)

        sync.signOut()
        advanceTimeBy(2.seconds) // past the debounce of the sync's own change notification
        assertEquals(SyncStatus.SignedOut, sync.status.value)
    }

    @Test fun aRevokedSessionAsksToSignInAgain() = runTest {
        val sync = SyncController(SyncEngine(db, driver, server, clock, testDispatchers), db, driver, testDispatchers, clock, backgroundScope)
        sync.start()
        sync.signIn("https://sync.example.com", "ada@example.com", "secret pw", createAccount = false)
        runCurrent()
        server.revoked = true
        sync.syncNow()
        advanceTimeBy(2.seconds)
        assertIs<SyncStatus.NeedsSignIn>(sync.status.value)

        server.revoked = false
        sync.signIn("https://sync.example.com", "ada@example.com", "secret pw", createAccount = false)
        advanceTimeBy(2.seconds)
        assertIs<SyncStatus.Synced>(sync.status.value)
    }
}
