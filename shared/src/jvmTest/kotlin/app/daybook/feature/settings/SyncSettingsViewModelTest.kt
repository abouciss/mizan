package app.daybook.feature.settings

import app.daybook.domain.repository.SyncAccount
import app.daybook.domain.repository.SyncAccountInfo
import app.daybook.domain.repository.SyncConflictInfo
import app.daybook.domain.repository.SyncSignInException
import app.daybook.domain.repository.SyncStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.TimeZone
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SyncSettingsViewModelTest {
    private class FakeSync : SyncAccount {
        override val status = MutableStateFlow<SyncStatus>(SyncStatus.SignedOut)
        override val account = MutableStateFlow<SyncAccountInfo?>(null)
        override val conflicts = flowOf(emptyList<SyncConflictInfo>())
        val attempts = mutableListOf<List<Any>>()
        var failWith: String? = null
        override suspend fun signIn(server: String, email: String, password: String, createAccount: Boolean) {
            attempts += listOf(server, email, password, createAccount)
            failWith?.let { throw SyncSignInException(it) }
            account.value = SyncAccountInfo(server, email, signedIn = true)
        }
        override suspend fun signOut() {}
        override fun syncNow() {}
        override suspend fun clearConflicts() {}
    }

    private val sync = FakeSync()
    private lateinit var vm: SyncSettingsViewModel

    @BeforeTest fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        vm = SyncSettingsViewModel(sync, TimeZone.UTC)
    }

    @AfterTest fun tearDown() = Dispatchers.resetMain()

    @Test fun incompleteDetailsAreExplainedBeforeAnythingIsSent() {
        vm.edit { it.copy(server = "sync.example.com", email = "ada@example.com", password = "secret") }
        vm.signIn(createAccount = false)
        assertEquals("Enter the server address, starting with https://.", vm.form.value.error)
        vm.edit { it.copy(server = "https://sync.example.com", password = "") }
        vm.signIn(createAccount = false)
        assertEquals("Enter your password.", vm.form.value.error)
        assertEquals(0, sync.attempts.size)
    }

    @Test fun aSuccessfulSignInForgetsThePassword() {
        vm.edit { it.copy(server = " https://sync.example.com ", email = "ada@example.com", password = "secret") }
        vm.signIn(createAccount = true)
        assertEquals(listOf<Any>("https://sync.example.com", "ada@example.com", "secret", true), sync.attempts.single())
        assertEquals(SyncForm(), vm.form.value)
    }

    @Test fun aRefusedSignInShowsWhyAndClearsThePassword() {
        sync.failWith = "Wrong email or password."
        vm.edit { it.copy(server = "https://sync.example.com", email = "ada@example.com", password = "nope") }
        vm.signIn(createAccount = false)
        val form = vm.form.value
        assertEquals("Wrong email or password.", form.error)
        assertEquals("" to 1, form.password to form.failures)
        vm.edit { it.copy(password = "x") }
        assertNull(vm.form.value.error, "editing clears the message")
    }

    @Test fun signingBackInReusesTheKnownServerAndEmail() {
        vm.edit { it.copy(password = "secret") }
        vm.signIn(createAccount = false, known = SyncAccountInfo("https://sync.example.com", "ada@example.com", signedIn = false))
        assertEquals(listOf<Any>("https://sync.example.com", "ada@example.com", "secret", false), sync.attempts.single())
    }

    @Test fun statusReadsPlainly() {
        val at = Instant.parse("2026-12-12T14:32:00Z")
        assertEquals("Off. Everything stays on this device.", vm.describe(SyncStatus.SignedOut))
        assertEquals("Synced at 14:32. 2 changes waiting.", vm.describe(SyncStatus.Synced(at, 2)))
        assertEquals("Can't reach the server. Retrying at 14:32. 1 change waiting.", vm.describe(SyncStatus.Offline("Can't reach the server.", at, 1)))
    }
}
