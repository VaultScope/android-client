package com.vaultscope.client.features.ocd

import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.SettingsBackupRestore
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalUriHandler
import com.vaultscope.client.app.LocalAppState
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.humanized
import com.vaultscope.client.core.ocdDomains
import com.vaultscope.client.core.ports
import com.vaultscope.client.features.services.ServiceController
import com.vaultscope.client.features.services.lifecycleSection
import com.vaultscope.client.features.services.powerSection
import com.vaultscope.client.features.services.serviceInfoSection
import com.vaultscope.client.model.OcdRuntime
import com.vaultscope.client.model.ServiceKind
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.ConfirmDialog
import com.vaultscope.client.ui.Footnote
import com.vaultscope.client.ui.LabeledRow
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.RefreshableList
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** OCD apps and game servers. */
@Composable
fun ContainerDetail(c: ServiceController) {
    val app = LocalAppState.current
    val nav = LocalPaneNav.current
    val uri = LocalUriHandler.current
    val service = c.service
    val runtime = c.runtime
    val isGame = service.kind == ServiceKind.Game
    val ports = rememberLoadable(service.id, "ports") { if (isGame) Api.ports(service.id) else emptyList() }
    val domains = rememberLoadable(service.id, "domains") { if (isGame) null else Api.ocdDomains(service.id) }
    var showReinstall by remember { mutableStateOf(false) }

    suspend fun reload() = coroutineScope {
        val a = async { c.refresh() }
        val b = async { ports.load() }
        val d = async { domains.load() }
        a.await(); b.await(); d.await()
    }

    LaunchedEffect(service.id) { c.refresh() }

    PaneScaffold(service.displayName) { padding ->
        RefreshableList(padding, onRefresh = ::reload) {
            serviceInfoSection(service, app.product(service))

            if (runtime != null && (runtime.isConfigured || runtime.state != null)) {
                section("Container") {
                    item {
                        LabeledRow("State") {
                            StatusLabel(
                                runtime.stateTitle,
                                when {
                                    runtime.isRunning -> Tone.Good
                                    runtime.isOffline -> Tone.Neutral
                                    else -> Tone.Warning
                                },
                            )
                        }
                    }
                    if (runtime.isSuspended) {
                        item { Footnote("Suspended by the host. Contact support.", color = MaterialTheme.colorScheme.error) }
                    }
                }
            }

            if (isGame) {
                val list = ports.value.orEmpty()
                if (list.isNotEmpty()) {
                    section("Connect") {
                        items(list, key = { "${it.ip}:${it.port}:${it.role}" }) { port ->
                            ValueRow(if (port.isPrimary) "Game address" else port.role.humanized, "${port.ip}:${port.port}", monospace = true)
                        }
                    }
                }
            } else {
                val list = domains.value?.domains.orEmpty()
                if (list.isNotEmpty()) {
                    section("Addresses") {
                        items(list, key = { it.id }) { domain ->
                            if (domain.dnsVerified) {
                                ActionRow(
                                    domain.domain,
                                    trailing = { Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Open") },
                                ) { uri.openUri("https://${domain.domain}") }
                            } else {
                                ActionRow(domain.domain, supporting = "Pending DNS", enabled = false) {}
                            }
                        }
                    }
                }
            }

            if (!service.isTerminated) {
                powerSection(
                    canStart = service.isRunning && runtime?.isRunning != true,
                    canStop = service.isRunning && (runtime?.isRunning ?: true),
                    busy = c.busyPower,
                    onAction = c::power,
                )

                section("Manage", key = "ocd-manage") {
                    item { ActionRow(if (isGame) "Server addresses" else "Domains", Icons.Outlined.Language) { nav.push(Screen.OcdDomains(service.id, isGame)) } }
                    item { ActionRow("Environment variables", Icons.Outlined.Tune) { nav.push(Screen.OcdEnvironment(service.id)) } }
                    item { ActionRow("Compose file", Icons.Outlined.Description) { nav.push(Screen.OcdCompose(service.id)) } }
                    item { ActionRow("Databases", Icons.Outlined.Storage) { nav.push(Screen.OcdDatabases(service.id)) } }
                    item { ActionRow("Logs", Icons.AutoMirrored.Outlined.Notes) { nav.push(Screen.OcdLogs(service.id)) } }
                    item { ActionRow("Version and updates", Icons.Outlined.SystemUpdate) { nav.push(Screen.OcdUpdates(service.id)) } }
                    item { ActionRow("Group", Icons.Outlined.Layers) { nav.push(Screen.OcdGroupPicker(service.id)) } }
                    item { ActionRow("Export", Icons.Outlined.Unarchive) { nav.push(Screen.OcdExport(service.id)) } }
                }

                section(null, key = "ocd-panel", footer = "Reinstalling resets the container to a fresh install. Files outside persistent volumes are lost.") {
                    item { ActionRow("Open in OCD Panel", Icons.AutoMirrored.Outlined.OpenInNew) { uri.openUri(panelUrl(runtime)) } }
                    item {
                        ActionRow(
                            "Reinstall container…",
                            Icons.Outlined.SettingsBackupRestore,
                            destructive = true,
                            enabled = !c.isWorking,
                        ) { showReinstall = true }
                    }
                }
            }

            lifecycleSection(c)
        }
    }

    if (showReinstall) {
        ConfirmDialog(
            title = "Reinstall container?",
            text = "The container is rebuilt from its template.",
            confirmLabel = "Reinstall",
            onConfirm = c::reinstallContainer,
            onDismiss = { showReinstall = false },
        )
    }
}

private fun panelUrl(runtime: OcdRuntime?): String {
    val base = (runtime?.panelUrl ?: "https://ocd.vaultscope.de").trimEnd('/')
    return "$base/auth/oauth/redirect/authentik"
}
