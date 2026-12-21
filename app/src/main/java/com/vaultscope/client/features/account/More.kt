package com.vaultscope.client.features.account

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.material.icons.outlined.Notifications
import com.vaultscope.client.notify.AccountWatch
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.PanTool
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.KeyboardCapitalization
import com.vaultscope.client.BuildConfig
import com.vaultscope.client.app.LocalAppState
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.deleteAccount
import com.vaultscope.client.core.discordStatus
import com.vaultscope.client.core.requestDataExport
import com.vaultscope.client.core.shortDate
import com.vaultscope.client.core.unlinkDiscord
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.ConfirmDialog
import com.vaultscope.client.ui.Footnote
import com.vaultscope.client.ui.FormNote
import com.vaultscope.client.ui.FormScaffold
import com.vaultscope.client.ui.LoadableList
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.PasswordField
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.StaticList
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import kotlinx.coroutines.launch
import com.vaultscope.client.R
import com.vaultscope.client.core.tr
import com.vaultscope.client.core.websiteUrl

// MARK: - Discord

@Composable
fun DiscordScreen() {
    val uri = LocalUriHandler.current
    val status = rememberLoadable { Api.discordStatus() }
    val actions = rememberActions()
    var confirmUnlink by remember { mutableStateOf(false) }

    PaneScaffold(tr(R.string.discord)) { padding ->
        LoadableList(status, padding) { value ->
            val username = value.username
            when {
                !value.available -> section(null, key = "off") { item { Footnote(tr(R.string.discord_linking_isn_t_available_right)) } }
                username != null -> {
                    section(null, key = "linked", footer = tr(R.string.your_discord_roles_update_automatically_with)) {
                        item { ValueRow(tr(R.string.linked_account), username) }
                        value.linkedAt?.let { item { ValueRow(tr(R.string.linked), it.shortDate) } }
                        value.lastError?.takeIf { it.isNotEmpty() }?.let { item { Footnote(it, color = MaterialTheme.colorScheme.error) } }
                    }
                    section(null, key = "unlink") {
                        item { ActionRow(tr(R.string.unlink_discord), Icons.Outlined.LinkOff, destructive = true, busy = actions.isBusy) { confirmUnlink = true } }
                    }
                }
                else -> section(null, key = "link", footer = tr(R.string.linking_needs_a_browser_sign_in)) {
                    item { Footnote(tr(R.string.link_discord_to_get_customer_roles), color = MaterialTheme.colorScheme.onSurface) }
                    item { ActionRow(tr(R.string.link_on_vaultscope_de), Icons.AutoMirrored.Outlined.OpenInNew) { uri.openUri(websiteUrl("/dashboard/discord")) } }
                }
            }
        }
    }

    if (confirmUnlink) {
        ConfirmDialog(
            title = tr(R.string.unlink_discord_2),
            text = tr(R.string.you_ll_lose_your_vaultscope_roles),
            confirmLabel = tr(R.string.unlink),
            onConfirm = { actions.run(success = tr(R.string.discord_unlinked), onSuccess = { status.load() }) { Api.unlinkDiscord() } },
            onDismiss = { confirmUnlink = false },
        )
    }
}

// MARK: - Data and privacy

@Composable
fun PrivacyScreen() {
    val nav = LocalPaneNav.current
    val uri = LocalUriHandler.current
    val actions = rememberActions()

    PaneScaffold(tr(R.string.data_and_privacy)) { padding ->
        StaticList(padding) {
            section(null, key = "export", footer = tr(R.string.we_ll_email_you_a_copy)) {
                item {
                    ActionRow(tr(R.string.request_data_export), Icons.Outlined.Download, busy = actions.isBusy) {
                        actions.run(success = tr(R.string.your_data_export_is_on_its)) { Api.requestDataExport() }
                    }
                }
            }
            section(null, key = "legal") {
                item { ActionRow(tr(R.string.privacy_policy), Icons.Outlined.PanTool) { uri.openUri(websiteUrl("/legal/privacy")) } }
                item { ActionRow(tr(R.string.terms_of_service), Icons.Outlined.Description) { uri.openUri(websiteUrl("/legal/terms")) } }
            }
            section(null, key = "delete", footer = tr(R.string.account_deletion_can_t_be_undone)) {
                item { ActionRow(tr(R.string.delete_account), destructive = true) { nav.push(Screen.DeleteAccount) } }
            }
        }
    }
}

@Composable
fun DeleteAccountScreen() {
    val app = LocalAppState.current
    val scope = rememberCoroutineScope()
    val actions = rememberActions()
    val password = rememberTextFieldState()
    var confirmation by rememberSaveable { mutableStateOf("") }

    FormScaffold(
        title = tr(R.string.delete_account_2),
        confirmLabel = tr(R.string.delete),
        canConfirm = password.text.isNotEmpty() && confirmation.trim().uppercase() == tr(R.string.delete_confirm_word).uppercase(),
        busy = actions.isBusy,
        onConfirm = {
            actions.run(onSuccess = { scope.launch { app.signOut() } }) { Api.deleteAccount(password.text.toString()) }
        },
    ) {
        Text(tr(R.string.this_permanently_deletes_your_vaultscope_account))
        PasswordField(password, tr(R.string.account_password))
        OutlinedTextField(
            confirmation, { confirmation = it },
            label = { Text(tr(R.string.type_x_to_confirm, tr(R.string.delete_confirm_word))) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        FormNote(tr(R.string.you_re_signed_out_once_the))
    }
}

// MARK: - App settings

@Composable
fun AppSettingsScreen() {
    val app = LocalAppState.current
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val canLock = remember {
        BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
    }

    var canPost by remember { mutableStateOf(AccountWatch.canPost(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted -> canPost = granted }
    // Coming back from Android settings re-checks the permission.
    LifecycleResumeEffect(Unit) {
        canPost = AccountWatch.canPost(context)
        onPauseOrDispose {}
    }
    val setNotifications: (Boolean) -> Unit = { enabled ->
        app.setNotifications(enabled)
        if (enabled && !canPost && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    PaneScaffold(tr(R.string.app_settings)) { padding ->
        StaticList(padding) {
            section(
                null, key = "lock",
                footer = if (canLock) {
                    tr(R.string.ask_for_your_fingerprint_face_or)
                } else {
                    tr(R.string.set_up_a_screen_lock_in)
                },
            ) {
                item {
                    ListItem(
                        onClick = { if (canLock) app.setAppLock(!app.appLockEnabled) },
                        enabled = canLock,
                        trailingContent = {
                            Switch(checked = app.appLockEnabled && canLock, onCheckedChange = app::setAppLock, enabled = canLock)
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) { Text(tr(R.string.require_screen_lock)) }
                }
            }
            section(
                null, key = "notifications",
                footer = tr(R.string.vaultscope_checks_your_account_about_every),
            ) {
                item {
                    ListItem(
                        onClick = { setNotifications(!app.notificationsEnabled) },
                        trailingContent = { Switch(checked = app.notificationsEnabled, onCheckedChange = setNotifications) },
                        supportingContent = if (app.notificationsEnabled && !canPost) ({ Text(tr(R.string.notifications_are_off_for_vaultscope_in)) }) else null,
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) { Text(tr(R.string.notifications)) }
                }
                if (app.notificationsEnabled && !canPost) {
                    item {
                        ActionRow(tr(R.string.open_notification_settings), Icons.Outlined.Notifications) {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        }
                    }
                }
            }
            section(null, key = "about") {
                item { ValueRow(tr(R.string.version), "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") }
                item { ActionRow("vaultscope.de", Icons.Outlined.Public) { uri.openUri(websiteUrl()) } }
                item { ActionRow(tr(R.string.service_status), Icons.Outlined.MonitorHeart) { uri.openUri("https://status.vaultscope.de") } }
            }
        }
    }
}
