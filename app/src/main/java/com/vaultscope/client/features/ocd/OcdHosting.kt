package com.vaultscope.client.features.ocd

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.humanized
import com.vaultscope.client.core.ocdCreateGroup
import com.vaultscope.client.core.ocdCreateNode
import com.vaultscope.client.core.ocdDeleteGroup
import com.vaultscope.client.core.ocdDeleteNode
import com.vaultscope.client.core.ocdGroupAction
import com.vaultscope.client.core.ocdGroups
import com.vaultscope.client.core.ocdNodes
import com.vaultscope.client.core.ocdUpdateGroup
import com.vaultscope.client.core.ocdVerifyNode
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.model.OcdGroup
import com.vaultscope.client.model.OcdNode
import com.vaultscope.client.model.PowerAction
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.Changes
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
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.TextInputDialog
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import com.vaultscope.client.features.services.PowerButtons

// MARK: - Groups

private val OcdGroup.subtitle: String
    get() {
        val count = serviceIds.size
        val apps = if (count == 1) "1 app" else "$count apps"
        return targetNodeName?.let { "$apps · $it" } ?: apps
    }

@Composable
fun OcdGroupsScreen() {
    val nav = LocalPaneNav.current
    val groups = rememberLoadable { Api.ocdGroups() }
    val actions = rememberActions()
    var pendingDelete by remember { mutableStateOf<OcdGroup?>(null) }

    LaunchedEffect(groups) { Changes.ocd.collect { groups.load() } }

    PaneScaffold(
        title = "Groups",
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.push(Screen.CreateGroup) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("New group") },
            )
        },
    ) { padding ->
        LoadableList(
            groups, padding,
            isEmpty = { it.isEmpty() },
            empty = { EmptyState(Icons.Outlined.Layers, "No groups", "Groups let apps share a private network and be controlled together.") },
        ) { list ->
            section(null, key = "groups") {
                list.forEach { group ->
                    item(key = group.id) {
                        ListItem(
                            onClick = { nav.push(Screen.OcdGroupDetail(group.id)) },
                            supportingContent = { Text(group.subtitle) },
                            trailingContent = {
                                if (actions.busy == group.id) {
                                    CircularProgressIndicator(Modifier.padding(12.dp))
                                } else {
                                    RowMenu(listOf(MenuEntry("Delete", Icons.Outlined.Delete, destructive = true) { pendingDelete = group }))
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) { Text(group.name) }
                    }
                }
            }
        }
    }

    pendingDelete?.let { group ->
        ConfirmDialog(
            title = "Delete ${group.name}?",
            text = "Apps in the group keep running but are removed from it.",
            confirmLabel = "Delete",
            onConfirm = {
                actions.run(group.id, success = "Group deleted", onSuccess = { Changes.ocd.tryEmit(Unit) }) { Api.ocdDeleteGroup(group.id) }
            },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
fun OcdGroupDetailScreen(id: String) {
    val groups = rememberLoadable(id) { Api.ocdGroups() }
    val group = groups.value?.firstOrNull { it.id == id }
    val actions = rememberActions()
    var renaming by remember { mutableStateOf(false) }

    PaneScaffold(group?.name ?: "Group") { padding ->
        LoadableList(groups, padding) { _ ->
            if (group == null) {
                item { EmptyState(Icons.Outlined.Layers, "Group not found", "It may have been deleted.") }
                return@LoadableList
            }
            section(null, key = "info") {
                item { ValueRow("Name", group.name) }
                if (group.description.isNotEmpty()) item { ValueRow("Description", group.description) }
                item { ValueRow("Apps", group.serviceIds.size.toString()) }
                group.targetNodeName?.let { node -> item { ValueRow("Runs on", node) } }
            }
            section("Power", footer = "Power actions apply to every app in the group.") {
                item {
                    val busy = PowerAction.entries.firstOrNull { actions.busy == it.name }
                    PowerButtons(
                        canStart = group.serviceIds.isNotEmpty(),
                        canStop = group.serviceIds.isNotEmpty(),
                        busy = busy,
                    ) { action ->
                        actions.run(action.name, success = action.progress) { Api.ocdGroupAction(group.id, action) }
                    }
                }
            }
            section(null, key = "rename") {
                item { ActionRow("Rename", Icons.Outlined.Edit, enabled = !actions.isBusy) { renaming = true } }
            }
        }
    }

    if (renaming && group != null) {
        TextInputDialog(
            title = "Rename group",
            label = "Name",
            initial = group.name,
            onConfirm = { name ->
                actions.run(success = "Renamed", onSuccess = { groups.load(); Changes.ocd.tryEmit(Unit) }) {
                    Api.ocdUpdateGroup(group.id, name, group.description)
                }
            },
            onDismiss = { renaming = false },
        )
    }
}

@Composable
fun CreateGroupScreen() {
    val nav = LocalPaneNav.current
    val actions = rememberActions()
    val nodes = rememberLoadable { runCatchingNodes() }
    var name by rememberSaveable { mutableStateOf("") }
    var description by rememberSaveable { mutableStateOf("") }
    var nodeId by rememberSaveable { mutableStateOf<String?>(null) }

    FormScaffold(
        title = "New group",
        confirmLabel = "Create",
        canConfirm = name.isNotBlank(),
        busy = actions.isBusy,
        onConfirm = {
            actions.run(success = "Group created", onSuccess = { Changes.ocd.tryEmit(Unit); nav.back() }) {
                Api.ocdCreateGroup(name.trim(), description.trim(), nodeId)
            }
        },
    ) {
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(description, { description = it }, label = { Text("Description (optional)") }, modifier = Modifier.fillMaxWidth())
        val list = nodes.value.orEmpty()
        if (list.isNotEmpty()) {
            Text("Run on", style = MaterialTheme.typography.titleSmall)
            Column {
                NodeChoice("VaultScope", selected = nodeId == null) { nodeId = null }
                list.forEach { node -> NodeChoice(node.name, selected = nodeId == node.id) { nodeId = node.id } }
            }
            FormNote("Choose one of your own servers, or leave it on VaultScope hosting.")
        }
    }
}

/** Nodes are optional for a group, so a failure to load them just hides the choice. */
private suspend fun runCatchingNodes(): List<OcdNode> = try {
    Api.ocdNodes()
} catch (e: Exception) {
    e.rethrowIfCancelled()
    emptyList()
}

@Composable
private fun NodeChoice(title: String, selected: Boolean, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = selected, onClick = onClick)
        Text(title)
    }
}

// MARK: - Nodes

@Composable
fun OcdNodesScreen() {
    val nav = LocalPaneNav.current
    val nodes = rememberLoadable { Api.ocdNodes() }
    val actions = rememberActions()
    var pendingDelete by remember { mutableStateOf<OcdNode?>(null) }

    LaunchedEffect(nodes) { Changes.ocd.collect { nodes.load() } }

    PaneScaffold(
        title = "Nodes",
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.push(Screen.AddNode) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text("Add node") },
            )
        },
    ) { padding ->
        LoadableList(
            nodes, padding,
            isEmpty = { it.isEmpty() },
            empty = { EmptyState(Icons.Outlined.AccountTree, "No nodes", "Connect your own server over SSH to run apps on it.") },
        ) { list ->
            section(null, key = "nodes", footer = "Verify a node to check its SSH connection and Docker.") {
                list.forEach { node ->
                    item(key = node.id) {
                        ListItem(
                            supportingContent = {
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusLabel(node.status.humanized, if (node.isVerified) Tone.Good else Tone.Warning)
                                        Text("· ${node.hostIp}:${node.sshPort}")
                                    }
                                    node.dockerVersion?.let { Text("Docker $it", style = MaterialTheme.typography.bodySmall) }
                                }
                            },
                            trailingContent = {
                                if (actions.busy == node.id) {
                                    CircularProgressIndicator(Modifier.padding(12.dp))
                                } else {
                                    RowMenu(
                                        listOf(
                                            MenuEntry("Verify connection", Icons.Outlined.Verified) {
                                                actions.run(node.id, success = "Node verified", onSuccess = { nodes.load() }) { Api.ocdVerifyNode(node.id) }
                                            },
                                            MenuEntry("Remove", Icons.Outlined.Delete, destructive = true) { pendingDelete = node },
                                        ),
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) { Text(node.name) }
                    }
                }
            }
        }
    }

    pendingDelete?.let { node ->
        ConfirmDialog(
            title = "Remove ${node.name}?",
            text = "VaultScope forgets this server's connection details. Nothing is deleted on the server itself.",
            confirmLabel = "Remove",
            onConfirm = { actions.run(node.id, success = "Node removed", onSuccess = { nodes.load() }) { Api.ocdDeleteNode(node.id) } },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
fun AddNodeScreen() {
    val nav = LocalPaneNav.current
    val actions = rememberActions()
    var name by rememberSaveable { mutableStateOf("") }
    var host by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("22") }
    var user by rememberSaveable { mutableStateOf("root") }
    // The private key isn't saved into instance state.
    var key by remember { mutableStateOf("") }
    val canAdd = name.isNotBlank() && host.isNotBlank() && user.isNotBlank() && key.isNotBlank() && port.trim().toIntOrNull() != null

    FormScaffold(
        title = "Add node",
        confirmLabel = "Add",
        canConfirm = canAdd,
        busy = actions.isBusy,
        onConfirm = {
            actions.run(success = "Node added", onSuccess = { Changes.ocd.tryEmit(Unit); nav.back() }) {
                Api.ocdCreateNode(name.trim(), host.trim(), port.trim().toInt(), user.trim(), key)
            }
        },
    ) {
        OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            host, { host = it },
            label = { Text("Host or IP address") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedTextField(
                port, { value -> port = value.filter(Char::isDigit) },
                label = { Text("SSH port") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                user, { user = it },
                label = { Text("SSH user") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.weight(2f),
            )
        }
        OutlinedTextField(
            key, { key = it },
            label = { Text("Private key") },
            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Ascii),
            modifier = Modifier.fillMaxWidth().heightIn(min = 160.dp),
        )
        FormNote("Paste an OpenSSH private key for a user that can run Docker. It's stored encrypted and used only to manage this node.")
    }
}
