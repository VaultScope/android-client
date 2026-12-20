package com.vaultscope.client.features.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.FolderShared
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vaultscope.client.app.LocalAppState
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.changePassword
import com.vaultscope.client.core.deletePasskey
import com.vaultscope.client.core.mfaDisable
import com.vaultscope.client.core.mfaEnable
import com.vaultscope.client.core.mfaSetup
import com.vaultscope.client.core.passkeys
import com.vaultscope.client.core.relative
import com.vaultscope.client.core.resetSftpPassword
import com.vaultscope.client.core.shortDate
import com.vaultscope.client.model.Passkey
import com.vaultscope.client.model.SftpPasswordReset
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.ConfirmDialog
import com.vaultscope.client.ui.Footnote
import com.vaultscope.client.ui.FormNote
import com.vaultscope.client.ui.FormScaffold
import com.vaultscope.client.ui.LabeledRow
import com.vaultscope.client.ui.LoadableList
import com.vaultscope.client.ui.LocalMessenger
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.MenuEntry
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.PasswordField
import com.vaultscope.client.ui.RefreshableList
import com.vaultscope.client.ui.RowMenu
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.SecretRow
import com.vaultscope.client.ui.StaticList
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.rememberShare
import com.vaultscope.client.ui.section
import kotlinx.coroutines.launch

@Composable
fun SecurityScreen() {
    val app = LocalAppState.current
    val nav = LocalPaneNav.current
    val passkeys = rememberLoadable { Api.passkeys() }
    val actions = rememberActions()
    var pendingPasskey by remember { mutableStateOf<Passkey?>(null) }
    var disablingMfa by remember { mutableStateOf(false) }
    val mfaOn = app.profile?.twoFactorEnabled == true

    PaneScaffold("Security") { padding ->
        RefreshableList(padding, onRefresh = { passkeys.load(); app.refreshProfile() }) {
            section(null, key = "password") {
                item { ActionRow("Change password", Icons.Outlined.Key) { nav.push(Screen.ChangePassword) } }
            }
            section("Two-factor authentication", key = "mfa", footer = "Adds a one-time code from an authenticator app to every sign-in.") {
                item { LabeledRow("Status") { StatusLabel(if (mfaOn) "On" else "Off", if (mfaOn) Tone.Good else Tone.Neutral) } }
                item {
                    if (mfaOn) {
                        ActionRow("Turn off two-factor…", destructive = true) { disablingMfa = true }
                    } else {
                        ActionRow("Set up two-factor", Icons.Outlined.PhonelinkLock) { nav.push(Screen.MfaSetup) }
                    }
                }
            }
            section("Passkeys", key = "passkeys", footer = "Add new passkeys from vaultscope.de in your browser. You can remove them here.") {
                val list = passkeys.value
                when {
                    list == null && passkeys.error != null -> item { Footnote(passkeys.error!!, color = MaterialTheme.colorScheme.error) }
                    list == null -> item { CircularProgressIndicator(Modifier.padding(16.dp)) }
                    list.isEmpty() -> item { Footnote("No passkeys yet") }
                    else -> list.forEach { passkey ->
                        item(key = passkey.id) {
                            ListItem(
                                supportingContent = {
                                    val detail = passkey.lastUsedAt?.let { "Last used ${it.relative}" } ?: passkey.createdAt?.let { "Added ${it.shortDate}" }
                                    detail?.let { Text(it) }
                                },
                                trailingContent = {
                                    if (actions.busy == passkey.id) {
                                        CircularProgressIndicator(Modifier.padding(12.dp))
                                    } else {
                                        RowMenu(listOf(MenuEntry("Remove", Icons.Outlined.Delete, destructive = true) { pendingPasskey = passkey }))
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            ) { Text(passkey.name) }
                        }
                    }
                }
            }
            section(null, key = "sftp", footer = "The SFTP password for the files of your apps and game servers.") {
                item { ActionRow("App file access password", Icons.Outlined.FolderShared) { nav.push(Screen.SftpPassword) } }
            }
        }
    }

    pendingPasskey?.let { passkey ->
        ConfirmDialog(
            title = "Remove ${passkey.name}?",
            text = "You can no longer sign in with this passkey.",
            confirmLabel = "Remove",
            onConfirm = { actions.run(passkey.id, success = "Passkey removed", onSuccess = { passkeys.load() }) { Api.deletePasskey(passkey.id) } },
            onDismiss = { pendingPasskey = null },
        )
    }
    if (disablingMfa) DisableMfaDialog { disablingMfa = false }
}

/** Shown after a change that bumps the session version: the server has signed this device out. */
@Composable
private fun SignedOutDialog(title: String, text: String) {
    val app = LocalAppState.current
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = {},
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onClick = { scope.launch { app.signOut() } }) { Text("Sign in again") } },
    )
}

@Composable
fun ChangePasswordScreen() {
    val actions = rememberActions()
    val current = rememberTextFieldState()
    val new = rememberTextFieldState()
    val confirm = rememberTextFieldState()
    var changed by remember { mutableStateOf(false) }
    val mismatch = confirm.text.isNotEmpty() && new.text.toString() != confirm.text.toString()
    val canSave = current.text.isNotEmpty() && new.text.isNotEmpty() && new.text.toString() == confirm.text.toString()

    FormScaffold(
        title = "Change password",
        confirmLabel = "Save",
        canConfirm = canSave,
        busy = actions.isBusy,
        onConfirm = {
            actions.run(onSuccess = { changed = true }) { Api.changePassword(current.text.toString(), new.text.toString()) }
        },
    ) {
        PasswordField(current, "Current password", imeAction = ImeAction.Next)
        PasswordField(new, "New password", imeAction = ImeAction.Next)
        PasswordField(confirm, "Confirm new password", supportingText = if (mismatch) "The passwords don't match." else null)
        FormNote("For security, changing your password signs you out everywhere, including this device.")
    }

    if (changed) SignedOutDialog("Password changed", "Sign in with your new password to continue.")
}

@Composable
fun MfaSetupScreen() {
    val uri = LocalUriHandler.current
    val messenger = LocalMessenger.current
    val share = rememberShare()
    val app = LocalAppState.current
    val scope = rememberCoroutineScope()
    val setup = rememberLoadable { Api.mfaSetup() }
    val actions = rememberActions()
    var code by remember { mutableStateOf("") }
    var recoveryCodes by remember { mutableStateOf<List<String>?>(null) }

    val codes = recoveryCodes
    if (codes != null) {
        // Two-factor is on; the session is no longer valid, so leaving this screen means signing in again.
        PaneScaffold("Recovery codes") { padding ->
            StaticList(padding) {
                section(
                    null, key = "codes",
                    footer = "Two-factor is on. Save these one-time codes somewhere safe. Each one signs you in if you lose your authenticator. They won't be shown again.",
                ) {
                    item {
                        SelectionContainer {
                            Text(codes.joinToString("\n"), fontFamily = FontFamily.Monospace, modifier = Modifier.padding(16.dp))
                        }
                    }
                }
                section(null, key = "done", footer = "For security, you'll be signed out and asked for a code the next time you sign in.") {
                    item { ActionRow("Save or share codes", Icons.Outlined.Share) { share(codes.joinToString("\n"), "VaultScope recovery codes") } }
                    item {
                        Button(onClick = { scope.launch { app.signOut() } }, modifier = Modifier.padding(16.dp)) { Text("Done, sign in again") }
                    }
                }
            }
        }
        return
    }

    PaneScaffold("Two-factor setup") { padding ->
        LoadableList(setup, padding) { info ->
                section("1. Add VaultScope", footer = "Open the link to add the account to your authenticator, or copy the setup key and enter it manually.") {
                    if (info.url.isNotEmpty()) {
                        item {
                            ActionRow("Open in authenticator app", Icons.AutoMirrored.Outlined.OpenInNew) {
                                try {
                                    uri.openUri(info.url)
                                } catch (e: IllegalArgumentException) {
                                    messenger.show("No authenticator app is installed. Copy the setup key instead.")
                                }
                            }
                        }
                    }
                    item { ValueRow("Setup key", info.secret, monospace = true, sensitive = true) }
                }
                section("2. Confirm") {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { value -> code = value.filter(Char::isDigit).take(6) },
                                label = { Text("6-digit code") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(enabled = code.length == 6 && !actions.isBusy, onClick = {
                                actions.run { recoveryCodes = Api.mfaEnable(code) }
                            }) { Text("Turn on") }
                        }
                    }
                }
        }
    }
}

@Composable
private fun DisableMfaDialog(onDismiss: () -> Unit) {
    val actions = rememberActions()
    var usePassword by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf("") }
    val password = rememberTextFieldState()
    var done by remember { mutableStateOf(false) }

    if (done) {
        SignedOutDialog("Two-factor turned off", "For security, you've been signed out. Sign in again to continue.")
        return
    }
    val canSubmit = (if (usePassword) password.text.isNotEmpty() else code.isNotBlank()) && !actions.isBusy

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Turn off two-factor") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!usePassword, { usePassword = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Code") }
                    SegmentedButton(usePassword, { usePassword = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Password") }
                }
                if (usePassword) {
                    PasswordField(password, "Account password")
                } else {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text("Authentication or recovery code") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    )
                }
                Text("Turning off two-factor makes your account less secure.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = canSubmit, onClick = {
                actions.run(onSuccess = { done = true }) {
                    Api.mfaDisable(if (usePassword) null else code.trim(), if (usePassword) password.text.toString() else null)
                }
            }) { Text("Turn off", color = if (canSubmit) MaterialTheme.colorScheme.error else Color.Unspecified) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun SftpPasswordScreen() {
    val actions = rememberActions()
    val password = rememberTextFieldState()
    var result by remember { mutableStateOf<SftpPasswordReset?>(null) }

    val done = result
    if (done != null) {
        PaneScaffold("File access password") { padding ->
            StaticList(padding) {
                section(null, key = "result", footer = "This is the only time the password is shown. Save it now.") {
                    item { ValueRow("Username", done.username, monospace = true) }
                    item { SecretRow("Password") { done.password } }
                }
            }
        }
        return
    }

    FormScaffold(
        title = "File access password",
        confirmLabel = "Create",
        canConfirm = password.text.isNotEmpty(),
        busy = actions.isBusy,
        onConfirm = { actions.run(success = "New password created") { result = Api.resetSftpPassword(password.text.toString()) } },
    ) {
        PasswordField(password, "Account password")
        FormNote("Confirm it's you to create a new file access password. The old one stops working.")
    }
}
