package app.daybook.feature.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import app.daybook.designsystem.Button
import app.daybook.designsystem.ButtonStyle
import app.daybook.designsystem.Mizan
import app.daybook.designsystem.Dimension
import app.daybook.designsystem.SectionHeader
import app.daybook.designsystem.Spacing
import app.daybook.designsystem.Text
import app.daybook.designsystem.TextField
import app.daybook.domain.formatTime
import app.daybook.domain.repository.SyncAccount
import app.daybook.domain.repository.SyncAccountInfo
import app.daybook.domain.repository.SyncConflictInfo
import app.daybook.domain.repository.SyncSignInException
import app.daybook.domain.repository.SyncStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import app.daybook.designsystem.LocalTouch

/** The sign-in form; the password is never kept beyond a sign-in attempt. */
data class SyncForm(
    val server: String = "",
    val email: String = "",
    val password: String = "",
    val busy: Boolean = false,
    val error: String? = null,
    /** Failed attempts; the password field empties itself after each. */
    val failures: Int = 0,
)

class SyncSettingsViewModel(private val sync: SyncAccount, private val timeZone: TimeZone) : ViewModel() {
    val status: StateFlow<SyncStatus> = sync.status
    val account: StateFlow<SyncAccountInfo?> = sync.account.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
    val conflicts: StateFlow<List<SyncConflictInfo>> =
        sync.conflicts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _form = MutableStateFlow(SyncForm())
    val form: StateFlow<SyncForm> = _form.asStateFlow()

    fun edit(change: (SyncForm) -> SyncForm) = _form.update { change(it).copy(error = null) }

    fun signIn(createAccount: Boolean, known: SyncAccountInfo? = account.value) {
        val f = _form.value
        val server = f.server.ifBlank { known?.server.orEmpty() }.trim()
        val email = f.email.ifBlank { known?.email.orEmpty() }.trim()
        val problem = when {
            !server.startsWith("https://") && !server.startsWith("http://") -> "Enter the server address, starting with https://."
            !email.contains('@') -> "Enter your email address."
            f.password.isEmpty() -> "Enter your password."
            else -> null
        }
        if (problem != null) {
            _form.update { it.copy(error = problem) }
            return
        }
        _form.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                sync.signIn(server, email, f.password, createAccount)
                _form.value = SyncForm()
            } catch (e: CancellationException) {
                throw e
            } catch (e: SyncSignInException) {
                _form.update { it.copy(busy = false, password = "", error = e.message, failures = it.failures + 1) }
            } catch (e: Exception) {
                _form.update { it.copy(busy = false, password = "", error = "Couldn't sign in.", failures = it.failures + 1) }
            }
        }
    }

    fun signOut() {
        viewModelScope.launch { sync.signOut() }
    }

    fun syncNow() = sync.syncNow()

    fun clearConflicts() {
        viewModelScope.launch { sync.clearConflicts() }
    }

    fun describe(status: SyncStatus): String = when (status) {
        SyncStatus.SignedOut -> "Off. Everything stays on this device."
        is SyncStatus.NeedsSignIn -> "The session ended. Sign in again to resume." + waiting(status.pending)
        is SyncStatus.Syncing -> "Syncing…"
        is SyncStatus.Synced -> "Synced at ${clock(status.at)}." + waiting(status.pending)
        is SyncStatus.Offline -> "${status.reason} Retrying at ${clock(status.retryAt)}." + waiting(status.pending)
    }

    private fun waiting(pending: Int) = when (pending) {
        0 -> ""
        1 -> " 1 change waiting."
        else -> " $pending changes waiting."
    }

    private fun clock(at: Instant) = formatTime(at.toLocalDateTime(timeZone).time)
}

@Composable
fun SyncSection(viewModel: SyncSettingsViewModel, labelWidth: androidx.compose.ui.unit.Dp) {
    val status by viewModel.status.collectAsStateWithLifecycle()
    val account by viewModel.account.collectAsStateWithLifecycle()
    val form by viewModel.form.collectAsStateWithLifecycle()
    val conflicts by viewModel.conflicts.collectAsStateWithLifecycle()
    val signedIn = account?.signedIn == true
    val colors = Mizan.colors

    SectionHeader("Sync", Modifier.padding(top = Spacing.l), inset = false)
    FormRow("Status", labelWidth) {
        Text(
            viewModel.describe(status),
            Modifier.weight(1f, fill = false),
            color = if (status is SyncStatus.Offline || status is SyncStatus.NeedsSignIn) colors.danger else colors.textPrimary,
            maxLines = 2,
        )
        if (signedIn) Button("Sync now", viewModel::syncNow, Modifier.padding(start = Spacing.s))
    }

    if (signedIn) {
        val info = account!!
        FormRow("Account", labelWidth) {
            Text("${info.email} on ${info.server}", Modifier.weight(1f, fill = false), color = colors.textSecondary, maxLines = 2)
            Button("Sign out", viewModel::signOut, Modifier.padding(start = Spacing.s))
        }
    } else {
        SignInForm(viewModel, form, account, labelWidth)
    }

    if (conflicts.isNotEmpty()) {
        FormRow("Overruled", labelWidth) {
            Text(
                "${conflicts.size} edit${if (conflicts.size == 1) " was" else "s were"} replaced by a change from another device.",
                Modifier.weight(1f, fill = false),
                color = colors.textSecondary,
                maxLines = 2,
            )
            Button("Clear", viewModel::clearConflicts, Modifier.padding(start = Spacing.s))
        }
        Column(Modifier.padding(start = labelWidth + Spacing.s, end = Spacing.s, bottom = Spacing.s)) {
            conflicts.take(5).forEach { c ->
                Text(
                    "${c.what} · ${c.fields}: kept ${c.remoteValue ?: "deleted"}, replaced ${c.localValue ?: "deleted"}",
                    style = Mizan.type.caption,
                    color = colors.textTertiary,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun SignInForm(viewModel: SyncSettingsViewModel, form: SyncForm, account: SyncAccountInfo?, labelWidth: androidx.compose.ui.unit.Dp) {
    // Field text lives in the composable (cursor and selection); the ViewModel gets plain strings.
    var server by remember(account) { mutableStateOf(TextFieldValue(account?.server.orEmpty())) }
    var email by remember(account) { mutableStateOf(TextFieldValue(account?.email.orEmpty())) }
    var password by remember(form.failures) { mutableStateOf(TextFieldValue()) }

    fun push() = viewModel.edit { it.copy(server = server.text, email = email.text, password = password.text) }

    FormRow("Server", labelWidth) {
        TextField(server, { server = it; push() }, fieldWidth(), placeholder = "https://sync.example.com", keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next, keepKeyboard = true)
    }
    FormRow("Email", labelWidth) {
        TextField(email, { email = it; push() }, fieldWidth(), keyboardType = KeyboardType.Email, imeAction = ImeAction.Next, keepKeyboard = true)
    }
    FormRow("Password", labelWidth) {
        TextField(
            password,
            { password = it; push() },
            fieldWidth(),
            visualTransformation = PasswordVisualTransformation(),
            keyboardType = KeyboardType.Password,
            onSubmit = { viewModel.signIn(createAccount = false) },
        )
    }
    Row(
        Modifier.padding(start = if (LocalTouch.current) 0.dp else labelWidth + Spacing.s, top = if (LocalTouch.current) Spacing.m else Spacing.xs, bottom = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.s),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Button("Sign in", { viewModel.signIn(createAccount = false) }, style = ButtonStyle.Primary, enabled = !form.busy)
        Button("Create account", { viewModel.signIn(createAccount = true) }, style = ButtonStyle.Secondary, enabled = !form.busy)
        if (form.busy) Text("Connecting…", color = Mizan.colors.textTertiary)
    }
    form.error?.let {
        Text(it, Modifier.padding(start = if (LocalTouch.current) Spacing.xs else labelWidth + Spacing.s, bottom = Spacing.xs), color = Mizan.colors.danger, maxLines = 3)
    }
}

/** Text fields are sized for what goes in them, not stretched to the window. */
private val FieldWidth = 320.dp

/** A field's width: its own on a desktop, the screen's on a phone. */
@Composable
private fun fieldWidth(): Modifier = if (LocalTouch.current) Modifier.fillMaxWidth() else Modifier.width(FieldWidth)

@Composable
private fun FormRow(label: String, labelWidth: androidx.compose.ui.unit.Dp, content: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    if (LocalTouch.current) {
        Column(Modifier.fillMaxWidth().padding(vertical = Spacing.xs)) {
            Text(label, Modifier.padding(start = Spacing.xs, bottom = Spacing.xs), style = Mizan.type.caption, color = Mizan.colors.textSecondary)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, content = content)
        }
        return
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = Dimension.rowHeight).padding(horizontal = Spacing.s, vertical = Spacing.xxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(labelWidth), color = Mizan.colors.textSecondary)
        content()
    }
}
