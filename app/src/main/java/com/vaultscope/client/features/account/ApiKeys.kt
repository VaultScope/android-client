package com.vaultscope.client.features.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.apiKeys
import com.vaultscope.client.core.createApiKey
import com.vaultscope.client.core.relative
import com.vaultscope.client.core.revokeApiKey
import com.vaultscope.client.core.shortDate
import com.vaultscope.client.model.ApiKey
import com.vaultscope.client.ui.ConfirmDialog
import com.vaultscope.client.ui.EmptyState
import com.vaultscope.client.ui.FormNote
import com.vaultscope.client.ui.FormScaffold
import com.vaultscope.client.ui.LoadableList
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.MenuEntry
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.RowMenu
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberCopy
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.rememberShare
import com.vaultscope.client.ui.section
import kotlinx.coroutines.flow.MutableSharedFlow
import androidx.compose.runtime.LaunchedEffect

/** The permissions a customer API key can carry, matching VAMOS `auth/permissions.rs`. */
object KeyPermissions {
    data class Permission(val id: String, val label: String)
    data class Group(val label: String, val permissions: List<Permission>)
    data class Preset(val label: String, val detail: String, val scopes: List<String>, val channels: Set<String>)

    val groups = listOf(
        Group("Services", listOf(Permission("services:read", "View services"), Permission("services:power", "Power actions"), Permission("services:manage", "Manage lifecycle"))),
        Group("OCD apps", listOf(Permission("ocd:read", "View OCD"), Permission("ocd:manage", "Manage OCD"))),
        Group("Orders", listOf(Permission("orders:ocd", "Order OCD apps"), Permission("orders:create", "Order any product"))),
        Group("Billing", listOf(Permission("billing:read", "View billing"), Permission("billing:pay", "Pay and buy add-ons"))),
        Group("Support", listOf(Permission("tickets:read", "Read tickets"), Permission("tickets:write", "Write tickets"))),
        Group("Account", listOf(Permission("account:read", "View account"))),
    )

    val all: List<String> = groups.flatMap { group -> group.permissions.map { it.id } }

    val presets = listOf(
        Preset("Read only", "See services, apps, invoices and tickets. Can't change anything.",
            listOf("account:read", "billing:read", "ocd:read", "services:read", "tickets:read"), setOf("api", "mcp")),
        Preset("Operate services", "Power actions, logs, environment and domains. No ordering or billing.",
            listOf("ocd:manage", "ocd:read", "services:power", "services:read"), setOf("api", "mcp")),
        Preset("Support only", "Read and write tickets; sees services to reference them.",
            listOf("services:read", "tickets:read", "tickets:write"), setOf("api", "mcp")),
        Preset("MCP only (full)", "Everything, but only through the hosted VaultScope MCP server.", all, setOf("mcp")),
        Preset("API only (full)", "Everything, but only for direct REST calls.", all, setOf("api")),
    )

    private val labels = groups.flatMap { it.permissions }.associate { it.id to it.label }

    /** Sends `full` when every permission is selected, as the website does. */
    fun normalize(selected: Set<String>): List<String> = if (all.all(selected::contains)) listOf("full") else all.filter(selected::contains)

    fun describe(scopes: List<String>): String = when {
        "full" in scopes -> "Full access"
        else -> scopes.joinToString(", ") { labels[it] ?: it }
    }
}

private val createdKeys = MutableSharedFlow<ApiKey>(extraBufferCapacity = 1)

@Composable
fun ApiKeysScreen() {
    val nav = LocalPaneNav.current
    val keys = rememberLoadable { Api.apiKeys() }
    val actions = rememberActions()
    var pendingRevoke by remember { mutableStateOf<ApiKey?>(null) }
    var created by remember { mutableStateOf<ApiKey?>(null) }

    LaunchedEffect(keys) {
        createdKeys.collect { key ->
            created = key
            keys.load()
        }
    }

    PaneScaffold(
        title = "API keys",
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.push(Screen.CreateApiKey) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("New key") },
            )
        },
    ) { padding ->
        LoadableList(
            keys, padding,
            isEmpty = { it.isEmpty() },
            empty = { EmptyState(Icons.Outlined.Key, "No API keys", "Keys let scripts, the Discord bot and AI tools use your account with limited permissions.") },
        ) { list ->
            section(null, key = "keys") {
                list.forEach { key ->
                    item(key = key.id) {
                        ListItem(
                            overlineContent = { Text("${key.keyPrefix}…", fontFamily = FontFamily.Monospace) },
                            supportingContent = {
                                Column {
                                    Text(KeyPermissions.describe(key.scopes))
                                    val parts = buildList {
                                        add(key.channels.sorted().joinToString(" + ") { it.uppercase() })
                                        add(key.lastUsedAt?.let { "Used ${it.relative}" } ?: "Never used")
                                        key.expiresAt?.let { add("Expires ${it.shortDate}") }
                                    }
                                    Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                                }
                            },
                            trailingContent = {
                                if (actions.busy == key.id) {
                                    CircularProgressIndicator(Modifier.padding(12.dp))
                                } else {
                                    RowMenu(listOf(MenuEntry("Revoke", Icons.Outlined.Delete, destructive = true) { pendingRevoke = key }))
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) { Text(key.name) }
                    }
                }
            }
        }
    }

    pendingRevoke?.let { key ->
        ConfirmDialog(
            title = "Revoke ${key.name}?",
            text = "Anything using this key stops working immediately.",
            confirmLabel = "Revoke",
            onConfirm = { actions.run(key.id, success = "Key revoked", onSuccess = { keys.load() }) { Api.revokeApiKey(key.id) } },
            onDismiss = { pendingRevoke = null },
        )
    }
    created?.let { key -> NewKeyDialog(key) { created = null } }
}

@Composable
private fun NewKeyDialog(key: ApiKey, onDismiss: () -> Unit) {
    val copy = rememberCopy()
    val share = rememberShare()
    val token = key.token
    AlertDialog(
        // The token is shown once; only Done closes it, so it isn't dismissed by accident.
        onDismissRequest = {},
        title = { Text("Your new key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(key.name, style = MaterialTheme.typography.titleSmall)
                SelectionContainer { Text(token ?: "Unavailable", fontFamily = FontFamily.Monospace) }
                Text("Copy this key now. For your security it won't be shown again.", style = MaterialTheme.typography.bodySmall)
                if (token != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { copy(token, true) }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                            Text("Copy", Modifier.padding(start = 8.dp))
                        }
                        TextButton(onClick = { share(token, key.name) }) {
                            Icon(Icons.Outlined.Share, contentDescription = null)
                            Text("Share", Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}

private val expiryOptions = listOf(30 to "30 days", 90 to "90 days", 365 to "1 year", 0 to "Never")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateApiKeyScreen() {
    val nav = LocalPaneNav.current
    val actions = rememberActions()
    var name by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(KeyPermissions.presets[0].scopes.toSet()) }
    var channels by rememberSaveable { mutableStateOf(setOf("api", "mcp")) }
    var expiry by rememberSaveable { mutableStateOf(90) }

    FormScaffold(
        title = "New API key",
        confirmLabel = "Create",
        canConfirm = name.isNotBlank() && selected.isNotEmpty() && channels.isNotEmpty(),
        busy = actions.isBusy,
        onConfirm = {
            actions.run(onSuccess = { nav.back() }) {
                val key = Api.createApiKey(name.trim(), expiry.takeIf { it > 0 }, KeyPermissions.normalize(selected), channels.sorted())
                createdKeys.tryEmit(key)
            }
        },
    ) {
        OutlinedTextField(
            name, { name = it },
            label = { Text("Name") },
            supportingText = { Text("For example \"Home automation\" or \"Discord bot\".") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text("Start from a preset", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        KeyPermissions.presets.forEach { preset ->
            ListItem(
                onClick = {
                    selected = preset.scopes.toSet()
                    channels = preset.channels
                },
                selected = selected == preset.scopes.toSet() && channels == preset.channels,
                supportingContent = { Text(preset.detail) },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            ) { Text(preset.label) }
        }

        KeyPermissions.groups.forEach { group ->
            Text(group.label, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            group.permissions.forEach { permission ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(permission.label, Modifier.weight(1f))
                    Switch(
                        checked = permission.id in selected,
                        onCheckedChange = { on -> selected = if (on) selected + permission.id else selected - permission.id },
                    )
                }
            }
        }

        Text("Where it can be used", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        listOf("api" to "REST API", "mcp" to "MCP server").forEach { (id, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = id in channels, onCheckedChange = { on -> channels = if (on) channels + id else channels - id })
                Text(label)
            }
        }

        Text("Expires", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            expiryOptions.forEach { (days, label) ->
                FilterChip(selected = expiry == days, onClick = { expiry = days }, label = { Text(label) })
            }
        }
        FormNote("The key is shown once after it's created.")
    }
}
