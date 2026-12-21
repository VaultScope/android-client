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
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

@Composable
fun SecurityScreen() {
    val app = LocalAppState.current
    val nav = LocalPaneNav.current
    val passkeys = rememberLoadable { Api.passkeys() }
    val actions = rememberActions()
    var pendingPasskey by remember { mutableStateOf<Passkey?>(null) }
    var disablingMfa by remember { mutableStateOf(false) }
    val mfaOn = app.profile?.twoFactorEnabled == true

    PaneScaffold(tr(R.string.security)) { padding ->
        RefreshableList(padding, onRefresh = { passkeys.load(); app.refreshProfile() }) {
            section(null, key = "password") {
                item { ActionRow(tr(R.string.change_password), Icons.Outlined.Key) { nav.push(Screen.ChangePassword) } }
            }
            section(tr(R.string.two_factor_authentication), key = "mfa", footer = tr(R.string.adds_a_one_time_code_from)) {
                item { LabeledRow(tr(R.string.status)) { StatusLabel(if (mfaOn) tr(R.string.on) else tr(R.string.off), if (mfaOn) Tone.Good else Tone.Neutral) } }
                item {
                    if (mfaOn) {
                        ActionRow(tr(R.string.turn_off_two_factor), destructive = true) { disablingMfa = true }
                    } else {
                        ActionRow(tr(R.string.set_up_two_factor), Icons.Outlined.PhonelinkLock) { nav.push(Screen.MfaSetup) }
                    }
                }
            }
            section(tr(R.string.passkeys), key = "passkeys", footer = tr(R.string.add_new_passkeys_from_vaultscope_de)) {
                val list = passkeys.value
                when {
                    list == null && passkeys.error != null -> item { Footnote(passkeys.error!!, color = MaterialTheme.colorScheme.error) }
                    list == null -> item { CircularProgressIndicator(Modifier.padding(16.dp)) }
                    list.isEmpty() -> item { Footnote(tr(R.string.no_passkeys_yet)) }
                    else -> list.forEach { passkey ->
                        item(key = passkey.id) {
                            ListItem(
                                supportingContent = {
                                    val detail = passkey.lastUsedAt?.let { tr(R.string.last_used_x, it.relative) } ?: passkey.createdAt?.let { tr(R.string.added_x, it.shortDate) }
                                    detail?.let { Text(it) }
                                },
                                trailingContent = {
                                    if (actions.busy == passkey.id) {
                                        CircularProgressIndicator(Modifier.padding(12.dp))
                                    } else {
                                        RowMenu(listOf(MenuEntry(tr(R.string.remove), Icons.Outlined.Delete, destructive = true) { pendingPasskey = passkey }))
                                    }
                                },
                                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                            ) { Text(passkey.name) }
                        }
                    }
                }
            }
            section(null, key = "sftp", footer = tr(R.string.the_sftp_password_for_the_files)) {
                item { ActionRow(tr(R.string.app_file_access_password), Icons.Outlined.FolderShared) { nav.push(Screen.SftpPassword) } }
            }
        }
    }

    pendingPasskey?.let { passkey ->
        ConfirmDialog(
            title = tr(R.string.remove_x, passkey.name),
            text = tr(R.string.you_can_no_longer_sign_in),
            confirmLabel = tr(R.string.remove),
            onConfirm = { actions.run(passkey.id, success = tr(R.string.passkey_removed), onSuccess = { passkeys.load() }) { Api.deletePasskey(passkey.id) } },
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
        confirmButton = { TextButton(onClick = { scope.launch { app.signOut() } }) { Text(tr(R.string.sign_in_again)) } },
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
        title = tr(R.string.change_password),
        confirmLabel = tr(R.string.save),
        canConfirm = canSave,
        busy = actions.isBusy,
        onConfirm = {
            actions.run(onSuccess = { changed = true }) { Api.changePassword(current.text.toString(), new.text.toString()) }
        },
    ) {
        PasswordField(current, tr(R.string.current_password), imeAction = ImeAction.Next)
        PasswordField(new, tr(R.string.new_password), imeAction = ImeAction.Next)
        PasswordField(confirm, tr(R.string.confirm_new_password), supportingText = if (mismatch) tr(R.string.the_passwords_don_t_match) else null)
        FormNote(tr(R.string.for_security_changing_your_password_signs))
    }

    if (changed) SignedOutDialog(tr(R.string.password_changed), tr(R.string.sign_in_with_your_new_password))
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
        PaneScaffold(tr(R.string.recovery_codes)) { padding ->
            StaticList(padding) {
                section(
                    null, key = "codes",
                    footer = tr(R.string.two_factor_is_on_save_these),
                ) {
                    item {
                        SelectionContainer {
                            Text(codes.joinToString("\n"), fontFamily = FontFamily.Monospace, modifier = Modifier.padding(16.dp))
                        }
                    }
                }
                section(null, key = "done", footer = tr(R.string.for_security_you_ll_be_signed)) {
                    item { ActionRow(tr(R.string.save_or_share_codes), Icons.Outlined.Share) { share(codes.joinToString("\n"), tr(R.string.vaultscope_recovery_codes)) } }
                    item {
                        Button(onClick = { scope.launch { app.signOut() } }, modifier = Modifier.padding(16.dp)) { Text(tr(R.string.done_sign_in_again)) }
                    }
                }
            }
        }
        return
    }

    PaneScaffold(tr(R.string.two_factor_setup)) { padding ->
        LoadableList(setup, padding) { info ->
                section(tr(R.string.n1_add_vaultscope), footer = tr(R.string.open_the_link_to_add_the)) {
                    if (info.url.isNotEmpty()) {
                        item {
                            ActionRow(tr(R.string.open_in_authenticator_app), Icons.AutoMirrored.Outlined.OpenInNew) {
                                try {
                                    uri.openUri(info.url)
                                } catch (e: IllegalArgumentException) {
                                    messenger.show(tr(R.string.no_authenticator_app_is_installed_copy))
                                }
                            }
                        }
                    }
                    item { ValueRow(tr(R.string.setup_key), info.secret, monospace = true, sensitive = true) }
                }
                section(tr(R.string.n2_confirm)) {
                    item {
                        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(
                                value = code,
                                onValueChange = { value -> code = value.filter(Char::isDigit).take(6) },
                                label = { Text(tr(R.string.n6_digit_code)) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Button(enabled = code.length == 6 && !actions.isBusy, onClick = {
                                actions.run { recoveryCodes = Api.mfaEnable(code) }
                            }) { Text(tr(R.string.turn_on)) }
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
        SignedOutDialog(tr(R.string.two_factor_turned_off), tr(R.string.for_security_you_ve_been_signed))
        return
    }
    val canSubmit = (if (usePassword) password.text.isNotEmpty() else code.isNotBlank()) && !actions.isBusy

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(R.string.turn_off_two_factor_2)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    SegmentedButton(!usePassword, { usePassword = false }, SegmentedButtonDefaults.itemShape(0, 2)) { Text(tr(R.string.code)) }
                    SegmentedButton(usePassword, { usePassword = true }, SegmentedButtonDefaults.itemShape(1, 2)) { Text(tr(R.string.password)) }
                }
                if (usePassword) {
                    PasswordField(password, tr(R.string.account_password))
                } else {
                    OutlinedTextField(
                        value = code,
                        onValueChange = { code = it },
                        label = { Text(tr(R.string.authentication_or_recovery_code)) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, autoCorrectEnabled = false),
                    )
                }
                Text(tr(R.string.turning_off_two_factor_makes_your), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(enabled = canSubmit, onClick = {
                actions.run(onSuccess = { done = true }) {
                    Api.mfaDisable(if (usePassword) null else code.trim(), if (usePassword) password.text.toString() else null)
                }
            }) { Text(tr(R.string.turn_off), color = if (canSubmit) MaterialTheme.colorScheme.error else Color.Unspecified) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
fun SftpPasswordScreen() {
    val actions = rememberActions()
    val password = rememberTextFieldState()
    var result by remember { mutableStateOf<SftpPasswordReset?>(null) }

    val done = result
    if (done != null) {
        PaneScaffold(tr(R.string.file_access_password)) { padding ->
            StaticList(padding) {
                section(null, key = "result", footer = tr(R.string.this_is_the_only_time_the)) {
                    item { ValueRow(tr(R.string.username), done.username, monospace = true) }
                    item { SecretRow(tr(R.string.password)) { done.password } }
                }
            }
        }
        return
    }

    FormScaffold(
        title = tr(R.string.file_access_password),
        confirmLabel = tr(R.string.create),
        canConfirm = password.text.isNotEmpty(),
        busy = actions.isBusy,
        onConfirm = { actions.run(success = tr(R.string.new_password_created)) { result = Api.resetSftpPassword(password.text.toString()) } },
    ) {
        PasswordField(password, tr(R.string.account_password))
        FormNote(tr(R.string.confirm_it_s_you_to_create))
    }
}
