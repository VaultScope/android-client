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
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

/** The permissions a customer API key can carry, matching VAMOS `auth/permissions.rs`. */
object KeyPermissions {
    data class Permission(val id: String, val label: String)
    data class Group(val label: String, val permissions: List<Permission>)
    data class Preset(val label: String, val detail: String, val scopes: List<String>, val channels: Set<String>)

    val groups get() = listOf(
        Group(tr(R.string.services), listOf(Permission("services:read", tr(R.string.view_services)), Permission("services:power", tr(R.string.power_actions)), Permission("services:manage", tr(R.string.manage_lifecycle)))),
        Group(tr(R.string.ocd_apps), listOf(Permission("ocd:read", tr(R.string.view_ocd)), Permission("ocd:manage", tr(R.string.manage_ocd)))),
        Group(tr(R.string.orders), listOf(Permission("orders:ocd", tr(R.string.order_ocd_apps)), Permission("orders:create", tr(R.string.order_any_product)))),
        Group(tr(R.string.billing), listOf(Permission("billing:read", tr(R.string.view_billing)), Permission("billing:pay", tr(R.string.pay_and_buy_add_ons)))),
        Group(tr(R.string.support), listOf(Permission("tickets:read", tr(R.string.read_tickets)), Permission("tickets:write", tr(R.string.write_tickets)))),
        Group(tr(R.string.account), listOf(Permission("account:read", tr(R.string.view_account)))),
    )

    val all: List<String> get() = groups.flatMap { group -> group.permissions.map { it.id } }

    val presets get() = listOf(
        Preset(tr(R.string.read_only), tr(R.string.see_services_apps_invoices_and_tickets),
            listOf("account:read", "billing:read", "ocd:read", "services:read", "tickets:read"), setOf("api", "mcp")),
        Preset(tr(R.string.operate_services), tr(R.string.power_actions_logs_environment_and_domains),
            listOf("ocd:manage", "ocd:read", "services:power", "services:read"), setOf("api", "mcp")),
        Preset(tr(R.string.support_only), tr(R.string.read_and_write_tickets_sees_services),
            listOf("services:read", "tickets:read", "tickets:write"), setOf("api", "mcp")),
        Preset(tr(R.string.mcp_only_full), tr(R.string.everything_but_only_through_the_hosted), all, setOf("mcp")),
        Preset(tr(R.string.api_only_full), tr(R.string.everything_but_only_for_direct_rest), all, setOf("api")),
    )

    private val labels get() = groups.flatMap { it.permissions }.associate { it.id to it.label }

    /** Sends `full` when every permission is selected, as the website does. */
    fun normalize(selected: Set<String>): List<String> = if (all.all(selected::contains)) listOf("full") else all.filter(selected::contains)

    fun describe(scopes: List<String>): String = when {
        "full" in scopes -> tr(R.string.full_access)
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
        title = tr(R.string.api_keys),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.push(Screen.CreateApiKey) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.new_key)) },
            )
        },
    ) { padding ->
        LoadableList(
            keys, padding,
            isEmpty = { it.isEmpty() },
            empty = { EmptyState(Icons.Outlined.Key, tr(R.string.no_api_keys), tr(R.string.keys_let_scripts_the_discord_bot)) },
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
                                        add(key.lastUsedAt?.let { tr(R.string.used_x, it.relative) } ?: tr(R.string.never_used))
                                        key.expiresAt?.let { add(tr(R.string.expires_x, it.shortDate)) }
                                    }
                                    Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                                }
                            },
                            trailingContent = {
                                if (actions.busy == key.id) {
                                    CircularProgressIndicator(Modifier.padding(12.dp))
                                } else {
                                    RowMenu(listOf(MenuEntry(tr(R.string.revoke), Icons.Outlined.Delete, destructive = true) { pendingRevoke = key }))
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
            title = tr(R.string.revoke_x, key.name),
            text = tr(R.string.anything_using_this_key_stops_working),
            confirmLabel = tr(R.string.revoke),
            onConfirm = { actions.run(key.id, success = tr(R.string.key_revoked), onSuccess = { keys.load() }) { Api.revokeApiKey(key.id) } },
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
        title = { Text(tr(R.string.your_new_key)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(key.name, style = MaterialTheme.typography.titleSmall)
                SelectionContainer { Text(token ?: tr(R.string.unavailable), fontFamily = FontFamily.Monospace) }
                Text(tr(R.string.copy_this_key_now_for_your), style = MaterialTheme.typography.bodySmall)
                if (token != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { copy(token, true) }) {
                            Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                            Text(tr(R.string.copy), Modifier.padding(start = 8.dp))
                        }
                        TextButton(onClick = { share(token, key.name) }) {
                            Icon(Icons.Outlined.Share, contentDescription = null)
                            Text(tr(R.string.share), Modifier.padding(start = 8.dp))
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.done)) } },
    )
}

private val expiryOptions get() = listOf(30 to tr(R.string.n30_days), 90 to tr(R.string.n90_days), 365 to tr(R.string.n1_year), 0 to tr(R.string.never))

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
        title = tr(R.string.new_api_key),
        confirmLabel = tr(R.string.create),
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
            label = { Text(tr(R.string.name)) },
            supportingText = { Text(tr(R.string.for_example_home_automation_or_discord)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Text(tr(R.string.start_from_a_preset), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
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

        Text(tr(R.string.where_it_can_be_used), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        listOf("api" to tr(R.string.rest_api), "mcp" to tr(R.string.mcp_server)).forEach { (id, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = id in channels, onCheckedChange = { on -> channels = if (on) channels + id else channels - id })
                Text(label)
            }
        }

        Text(tr(R.string.expires), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            expiryOptions.forEach { (days, label) ->
                FilterChip(selected = expiry == days, onClick = { expiry = days }, label = { Text(label) })
            }
        }
        FormNote(tr(R.string.the_key_is_shown_once_after))
    }
}
