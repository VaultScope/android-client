package com.vaultscope.client.features.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.vaultscope.client.app.LocalAppState
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.credentials
import com.vaultscope.client.core.get
import com.vaultscope.client.core.int
import com.vaultscope.client.core.ipmiSession
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.service
import com.vaultscope.client.core.str
import com.vaultscope.client.core.userMessage
import com.vaultscope.client.features.ocd.ContainerDetail
import com.vaultscope.client.model.ServiceKind
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.ConfirmDialog
import com.vaultscope.client.ui.ErrorState
import com.vaultscope.client.ui.LoadableList
import com.vaultscope.client.ui.LoadingState
import com.vaultscope.client.ui.LocalMessenger
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.RefreshableList
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.SecretRow
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

/** Loads a service, then shows the screen for its kind. */
@Composable
fun ServiceDetailScreen(id: String) {
    val loadable = rememberLoadable(id) { Api.service(id) }
    val service = loadable.value
    if (service == null) {
        val scope = rememberCoroutineScope()
        PaneScaffold("Service") { padding ->
            val error = loadable.error
            if (error != null) {
                ErrorState(error, onRetry = { scope.launch { loadable.load() } }, Modifier.padding(padding))
            } else {
                LoadingState(Modifier.padding(padding))
            }
        }
        return
    }

    val controller = rememberServiceController(service)
    val nav = LocalPaneNav.current
    LaunchedEffect(controller.deleted) { if (controller.deleted) nav.close() }

    when (controller.service.kind) {
        ServiceKind.Vps, ServiceKind.Dedicated -> ServerDetail(controller)
        ServiceKind.Ocd, ServiceKind.Game -> ContainerDetail(controller)
        ServiceKind.Storage -> StorageDetail(controller)
        ServiceKind.Other -> GenericDetail(controller)
    }
}

// MARK: - Cloud VPS and dedicated servers

@Composable
private fun ServerDetail(c: ServiceController) {
    val app = LocalAppState.current
    val nav = LocalPaneNav.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    val service = c.service
    val product = app.product(service)
    var showReinstall by remember { mutableStateOf(false) }
    var ipmi by remember { mutableStateOf<JsonElement?>(null) }
    var loadingIpmi by remember { mutableStateOf(false) }
    val osTemplate = service.config["os_template"].str ?: service.config["os"].str ?: "debian-12"

    LaunchedEffect(service.id) { c.refresh() }

    PaneScaffold(service.displayName) { padding ->
        RefreshableList(padding, onRefresh = c::refresh) {
            serviceInfoSection(service, product)

            val specs = product?.specRows.orEmpty().toMutableList()
            service.config["os_template"].str?.let { os -> if (specs.none { it.first == "Operating system" }) specs += "Operating system" to os }
            specificationsSection(specs)

            if (!service.isTerminated) {
                powerSection(canStart = service.canStart, canStop = service.canStop, busy = c.busyPower, onAction = c::power)

                section("Access") {
                    item {
                        ActionRow("Login credentials", Icons.Outlined.Key) { nav.push(Screen.ServerCredentials(service.id)) }
                    }
                    if (service.kind == ServiceKind.Dedicated) {
                        item {
                            ActionRow(
                                "Remote console (IPMI)",
                                Icons.Outlined.DesktopWindows,
                                enabled = service.isRunning,
                                busy = loadingIpmi,
                            ) {
                                scope.launch {
                                    loadingIpmi = true
                                    try {
                                        ipmi = Api.ipmiSession(service.id)
                                    } catch (e: Exception) {
                                        e.rethrowIfCancelled()
                                        messenger.show(e.userMessage)
                                    } finally {
                                        loadingIpmi = false
                                    }
                                }
                            }
                        }
                    }
                }

                section(null, key = "reinstall", footer = "Wipes the server and installs a fresh copy of $osTemplate. All data on it is lost.") {
                    item {
                        ActionRow(
                            "Reinstall operating system…",
                            Icons.Outlined.SettingsBackupRestore,
                            destructive = true,
                            enabled = !c.isWorking && service.isRunning,
                        ) { showReinstall = true }
                    }
                }
            }

            lifecycleSection(c)
        }
    }

    if (showReinstall) {
        ConfirmDialog(
            title = "Reinstall operating system?",
            text = "All data on this server will be erased and $osTemplate installed.",
            confirmLabel = "Reinstall",
            onConfirm = { c.reinstall(osTemplate) },
            onDismiss = { showReinstall = false },
        )
    }
    ipmi?.let { access -> IpmiDialog(access) { ipmi = null } }
}

@Composable
private fun IpmiDialog(access: JsonElement, onDismiss: () -> Unit) {
    val uri = LocalUriHandler.current
    val url = access["url"].str?.takeIf { it.startsWith("https://") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remote console") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("This session is temporary. Open the console and sign in with these credentials.")
                ValueRow("Username", access["username"].str ?: "admin", monospace = true)
                SecretRow("Password") { access["password"].str }
            }
        },
        confirmButton = {
            if (url != null) {
                TextButton(onClick = { uri.openUri(url) }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                    Text("Open console", Modifier.padding(start = 8.dp))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

@Composable
fun ServerCredentialsScreen(serviceId: String) {
    val data = rememberLoadable(serviceId) { Api.service(serviceId) to Api.credentials(serviceId) }
    PaneScaffold("Login credentials") { padding ->
        LoadableList(data, padding) { (service, creds) ->
            section(null, key = "creds", footer = "Change the password after your first sign-in.") {
                item { ValueRow("Username", creds.username, monospace = true) }
                item { SecretRow("Password") { creds.password } }
            }
            if (service.ip.isNotEmpty()) {
                section("Connect") {
                    item { ValueRow("SSH", "ssh ${creds.username}@${service.ip}", monospace = true) }
                }
            }
        }
    }
}

// MARK: - SFTP storage

private const val SFTP_HOST = "sftp.vaultscope.de"
private const val SFTP_PORT = 2022

@Composable
private fun StorageDetail(c: ServiceController) {
    val app = LocalAppState.current
    val service = c.service
    val product = app.product(service)
    val username = service.providerResourceId.ifEmpty { "vs_${service.id.take(8)}" }
    val quota = service.quotaGb ?: service.config["storage_gb"].int ?: product?.specs?.get("storage_gb").int

    LaunchedEffect(service.id) { c.refresh() }

    PaneScaffold(service.displayName) { padding ->
        RefreshableList(padding, onRefresh = c::refresh) {
            serviceInfoSection(service, product)
            if (quota != null) section("Storage") { item { ValueRow("Quota", "$quota GB") } }
            section("Connection", footer = "Use any SFTP client, such as FileZilla, Cyberduck or an Android file manager with SFTP support.") {
                item { ValueRow("Host", SFTP_HOST, monospace = true) }
                item { ValueRow("Port", "$SFTP_PORT", monospace = true) }
                item { ValueRow("Username", username, monospace = true) }
                item { SecretRow("Password") { Api.credentials(service.id).password } }
                item { ValueRow("Command", "sftp -P $SFTP_PORT $username@$SFTP_HOST", monospace = true) }
            }
            lifecycleSection(c)
        }
    }
}

// MARK: - Anything else

@Composable
private fun GenericDetail(c: ServiceController) {
    val app = LocalAppState.current
    LaunchedEffect(c.service.id) { c.refresh() }
    PaneScaffold(c.service.displayName) { padding ->
        RefreshableList(padding, onRefresh = c::refresh) {
            serviceInfoSection(c.service, app.product(c.service))
            lifecycleSection(c)
        }
    }
}
