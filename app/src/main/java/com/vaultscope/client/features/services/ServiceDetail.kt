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
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

/** Loads a service, then shows the screen for its kind. */
@Composable
fun ServiceDetailScreen(id: String) {
    val loadable = rememberLoadable(id) { Api.service(id) }
    val service = loadable.value
    if (service == null) {
        val scope = rememberCoroutineScope()
        PaneScaffold(tr(R.string.service)) { padding ->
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
            service.config["os_template"].str?.let { os -> if (specs.none { it.first == tr(R.string.operating_system) }) specs += tr(R.string.operating_system) to os }
            specificationsSection(specs)

            if (!service.isTerminated) {
                powerSection(canStart = service.canStart, canStop = service.canStop, busy = c.busyPower, onAction = c::power)

                section(tr(R.string.access)) {
                    item {
                        ActionRow(tr(R.string.login_credentials), Icons.Outlined.Key) { nav.push(Screen.ServerCredentials(service.id)) }
                    }
                    if (service.kind == ServiceKind.Dedicated) {
                        item {
                            ActionRow(
                                tr(R.string.remote_console_ipmi),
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

                section(null, key = "reinstall", footer = tr(R.string.wipes_the_server_and_installs_a, osTemplate)) {
                    item {
                        ActionRow(
                            tr(R.string.reinstall_operating_system),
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
            title = tr(R.string.reinstall_operating_system_2),
            text = tr(R.string.all_data_on_this_server_will, osTemplate),
            confirmLabel = tr(R.string.reinstall),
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
        title = { Text(tr(R.string.remote_console)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(tr(R.string.this_session_is_temporary_open_the))
                ValueRow(tr(R.string.username), access["username"].str ?: "admin", monospace = true)
                SecretRow(tr(R.string.password)) { access["password"].str }
            }
        },
        confirmButton = {
            if (url != null) {
                TextButton(onClick = { uri.openUri(url) }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = null)
                    Text(tr(R.string.open_console), Modifier.padding(start = 8.dp))
                }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.done)) } },
    )
}

@Composable
fun ServerCredentialsScreen(serviceId: String) {
    val data = rememberLoadable(serviceId) { Api.service(serviceId) to Api.credentials(serviceId) }
    PaneScaffold(tr(R.string.login_credentials)) { padding ->
        LoadableList(data, padding) { (service, creds) ->
            section(null, key = "creds", footer = tr(R.string.change_the_password_after_your_first)) {
                item { ValueRow(tr(R.string.username), creds.username, monospace = true) }
                item { SecretRow(tr(R.string.password)) { creds.password } }
            }
            if (service.ip.isNotEmpty()) {
                section(tr(R.string.connect)) {
                    item { ValueRow(tr(R.string.ssh), "ssh ${creds.username}@${service.ip}", monospace = true) }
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
            if (quota != null) section(tr(R.string.storage)) { item { ValueRow(tr(R.string.quota), "$quota GB") } }
            section(tr(R.string.connection), footer = tr(R.string.use_any_sftp_client_such_as)) {
                item { ValueRow(tr(R.string.host), SFTP_HOST, monospace = true) }
                item { ValueRow(tr(R.string.port), "$SFTP_PORT", monospace = true) }
                item { ValueRow(tr(R.string.username), username, monospace = true) }
                item { SecretRow(tr(R.string.password)) { Api.credentials(service.id).password } }
                item { ValueRow(tr(R.string.command), "sftp -P $SFTP_PORT $username@$SFTP_HOST", monospace = true) }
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
