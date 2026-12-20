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

// MARK: - Discord

@Composable
fun DiscordScreen() {
    val uri = LocalUriHandler.current
    val status = rememberLoadable { Api.discordStatus() }
    val actions = rememberActions()
    var confirmUnlink by remember { mutableStateOf(false) }

    PaneScaffold("Discord") { padding ->
        LoadableList(status, padding) { value ->
            val username = value.username
            when {
                !value.available -> section(null, key = "off") { item { Footnote("Discord linking isn't available right now.") } }
                username != null -> {
                    section(null, key = "linked", footer = "Your Discord roles update automatically with your VaultScope account.") {
                        item { ValueRow("Linked account", username) }
                        value.linkedAt?.let { item { ValueRow("Linked", it.shortDate) } }
                        value.lastError?.takeIf { it.isNotEmpty() }?.let { item { Footnote(it, color = MaterialTheme.colorScheme.error) } }
                    }
                    section(null, key = "unlink") {
                        item { ActionRow("Unlink Discord", Icons.Outlined.LinkOff, destructive = true, busy = actions.isBusy) { confirmUnlink = true } }
                    }
                }
                else -> section(null, key = "link", footer = "Linking needs a browser sign-in with Discord, so it happens on the website.") {
                    item { Footnote("Link Discord to get customer roles on the VaultScope server.", color = MaterialTheme.colorScheme.onSurface) }
                    item { ActionRow("Link on vaultscope.de", Icons.AutoMirrored.Outlined.OpenInNew) { uri.openUri("https://vaultscope.de/dashboard/discord") } }
                }
            }
        }
    }

    if (confirmUnlink) {
        ConfirmDialog(
            title = "Unlink Discord?",
            text = "You'll lose your VaultScope roles on Discord.",
            confirmLabel = "Unlink",
            onConfirm = { actions.run(success = "Discord unlinked", onSuccess = { status.load() }) { Api.unlinkDiscord() } },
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

    PaneScaffold("Data and privacy") { padding ->
        StaticList(padding) {
            section(null, key = "export", footer = "We'll email you a copy of the personal data we hold about you.") {
                item {
                    ActionRow("Request data export", Icons.Outlined.Download, busy = actions.isBusy) {
                        actions.run(success = "Your data export is on its way to your email address.") { Api.requestDataExport() }
                    }
                }
            }
            section(null, key = "legal") {
                item { ActionRow("Privacy policy", Icons.Outlined.PanTool) { uri.openUri("https://vaultscope.de/legal/privacy") } }
                item { ActionRow("Terms of service", Icons.Outlined.Description) { uri.openUri("https://vaultscope.de/legal/terms") } }
            }
            section(null, key = "delete", footer = "Account deletion can't be undone. You need to cancel all active services first.") {
                item { ActionRow("Delete account…", destructive = true) { nav.push(Screen.DeleteAccount) } }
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
        title = "Delete account",
        confirmLabel = "Delete",
        canConfirm = password.text.isNotEmpty() && confirmation.trim().uppercase() == "DELETE",
        busy = actions.isBusy,
        onConfirm = {
            actions.run(onSuccess = { scope.launch { app.signOut() } }) { Api.deleteAccount(password.text.toString()) }
        },
    ) {
        Text("This permanently deletes your VaultScope account. Open invoices stay on record for legal reasons.")
        PasswordField(password, "Account password")
        OutlinedTextField(
            confirmation, { confirmation = it },
            label = { Text("Type DELETE to confirm") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        FormNote("You're signed out once the account is deleted.")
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

    PaneScaffold("App settings") { padding ->
        StaticList(padding) {
            section(
                null, key = "lock",
                footer = if (canLock) {
                    "Ask for your fingerprint, face or screen lock when you return to VaultScope. Recent apps shows a blank preview."
                } else {
                    "Set up a screen lock in your device settings to use this."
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
                    ) { Text("Require screen lock") }
                }
            }
            section(
                null, key = "notifications",
                footer = "VaultScope checks your account about every 15 minutes and tells you when support replies, " +
                    "a service is ready, suspended or ends, or an invoice is due or overdue.",
            ) {
                item {
                    ListItem(
                        onClick = { setNotifications(!app.notificationsEnabled) },
                        trailingContent = { Switch(checked = app.notificationsEnabled, onCheckedChange = setNotifications) },
                        supportingContent = if (app.notificationsEnabled && !canPost) ({ Text("Notifications are off for VaultScope in Android settings.") }) else null,
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) { Text("Notifications") }
                }
                if (app.notificationsEnabled && !canPost) {
                    item {
                        ActionRow("Open notification settings", Icons.Outlined.Notifications) {
                            context.startActivity(
                                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
                            )
                        }
                    }
                }
            }
            section(null, key = "about") {
                item { ValueRow("Version", "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})") }
                item { ActionRow("vaultscope.de", Icons.Outlined.Public) { uri.openUri("https://vaultscope.de") } }
                item { ActionRow("Service status", Icons.Outlined.MonitorHeart) { uri.openUri("https://status.vaultscope.de") } }
            }
        }
    }
}
