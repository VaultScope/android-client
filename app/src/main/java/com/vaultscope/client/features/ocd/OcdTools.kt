package com.vaultscope.client.features.ocd

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.get
import com.vaultscope.client.core.ocdAssignGroup
import com.vaultscope.client.core.ocdCreateDatabase
import com.vaultscope.client.core.ocdDatabases
import com.vaultscope.client.core.ocdDeleteDatabase
import com.vaultscope.client.core.ocdExport
import com.vaultscope.client.core.ocdGroups
import com.vaultscope.client.core.ocdLogs
import com.vaultscope.client.core.ocdPortableBundle
import com.vaultscope.client.core.ocdResetDatabasePassword
import com.vaultscope.client.core.ocdUpdate
import com.vaultscope.client.core.ocdUpdateEnvironment
import com.vaultscope.client.core.ocdVersion
import com.vaultscope.client.core.pretty
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.service
import com.vaultscope.client.core.str
import com.vaultscope.client.core.userMessage
import com.vaultscope.client.model.OcdDatabase
import com.vaultscope.client.model.OcdLogs
import com.vaultscope.client.model.Service
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.Changes
import com.vaultscope.client.ui.ConfirmDialog
import com.vaultscope.client.ui.EmptyState
import com.vaultscope.client.ui.ErrorState
import com.vaultscope.client.ui.Footnote
import com.vaultscope.client.ui.FormNote
import com.vaultscope.client.ui.FormScaffold
import com.vaultscope.client.ui.LoadableList
import com.vaultscope.client.ui.LoadingState
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.MenuEntry
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.RowMenu
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.rememberShare
import com.vaultscope.client.ui.section
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

/** Loads the service for a sub-screen, showing progress or an error inside [title]'s frame until it's there. */
@Composable
private fun WithService(serviceId: String, title: String, content: @Composable (Service) -> Unit) {
    val loadable = rememberLoadable(serviceId, "service") { Api.service(serviceId) }
    val service = loadable.value
    if (service != null) {
        content(service)
        return
    }
    val scope = rememberCoroutineScope()
    PaneScaffold(title) { padding ->
        val error = loadable.error
        if (error != null) {
            ErrorState(error, onRetry = { scope.launch { loadable.load() } }, Modifier.padding(padding))
        } else {
            LoadingState(Modifier.padding(padding))
        }
    }
}

// MARK: - Environment

private class EnvRow(key: String, value: String) {
    val id: String = java.util.UUID.randomUUID().toString()
    var key by mutableStateOf(key)
    val value = TextFieldState(value)
    var revealed by mutableStateOf(false)
    val isSensitive: Boolean
        get() = listOf("PASSWORD", "SECRET", "TOKEN", "KEY", "PASS").any { key.uppercase().contains(it) }
}

@Composable
fun OcdEnvironmentScreen(serviceId: String) = WithService(serviceId, tr(R.string.environment)) { service ->
    val actions = rememberActions()
    val rows = remember(service.id) { mutableStateListOf<EnvRow>().apply { addAll(service.environment.map { EnvRow(it.first, it.second) }) } }
    var original by remember(service.id) { mutableStateOf(service.environment.toMap()) }
    val current = rows.filter { it.key.isNotBlank() }.associate { it.key.trim() to it.value.text.toString() }

    PaneScaffold(
        title = tr(R.string.environment),
        actions = {
            if (actions.isBusy) {
                CircularProgressIndicator(Modifier.padding(horizontal = 16.dp))
            } else {
                TextButton(
                    enabled = current != original,
                    onClick = {
                        val values = current
                        actions.run(success = tr(R.string.saved_restart_the_container_to_apply), onSuccess = { original = values }) {
                            Api.ocdUpdateEnvironment(service.id, values, service.ocdTemplateSlug, service.customComposeYaml)
                        }
                    },
                ) { Text(tr(R.string.save)) }
            }
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { rows.add(EnvRow("", "")) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.add_variable)) },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).imePadding().fillMaxSize(),
            contentPadding = PaddingValues(bottom = 96.dp),
        ) {
            section(null, key = "env", footer = tr(R.string.restart_the_container_after_saving_for)) {
                itemsIndexed(rows, key = { _, row -> row.id }) { index, row ->
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedTextField(
                                value = row.key,
                                onValueChange = { row.key = it },
                                label = { Text(tr(R.string.name)) },
                                singleLine = true,
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters, autoCorrectEnabled = false),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            if (row.isSensitive) {
                                OutlinedSecureTextField(
                                    state = row.value,
                                    label = { Text(tr(R.string.value)) },
                                    textObfuscationMode = if (row.revealed) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
                                    trailingIcon = {
                                        TextButton(onClick = { row.revealed = !row.revealed }) { Text(if (row.revealed) tr(R.string.hide) else tr(R.string.show)) }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                OutlinedTextField(
                                    state = row.value,
                                    label = { Text(tr(R.string.value)) },
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        IconButton(onClick = { rows.removeAt(index) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = tr(R.string.remove_x_2, row.key))
                        }
                    }
                }
            }
        }
    }
}

// MARK: - Compose file

@Composable
fun OcdComposeScreen(serviceId: String) = WithService(serviceId, tr(R.string.compose_file)) { service ->
    val actions = rememberActions()
    val loaded = rememberLoadable(service.id, "compose") {
        service.customComposeYaml ?: Api.ocdExport(service.id)["docker_compose_yml"].str.orEmpty()
    }
    var text by rememberSaveable(service.id) { mutableStateOf<String?>(null) }
    var original by remember(service.id) { mutableStateOf<String?>(null) }
    LaunchedEffect(loaded.value) {
        loaded.value?.let { yaml ->
            if (original == null) original = yaml
            if (text == null) text = yaml
        }
    }

    PaneScaffold(
        title = tr(R.string.compose_file),
        actions = {
            if (actions.isBusy) {
                CircularProgressIndicator(Modifier.padding(horizontal = 16.dp))
            } else {
                TextButton(
                    enabled = text != null && text != original,
                    onClick = {
                        val yaml = text.orEmpty()
                        actions.run(success = tr(R.string.compose_file_saved), onSuccess = { original = yaml }) {
                            Api.ocdUpdateEnvironment(service.id, service.environment.toMap(), service.ocdTemplateSlug, yaml)
                        }
                    },
                ) { Text(tr(R.string.save)) }
            }
        },
    ) { padding ->
        val scope = rememberCoroutineScope()
        val current = text
        when {
            current != null -> OutlinedTextField(
                value = current,
                onValueChange = { text = it },
                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
                modifier = Modifier.padding(padding).imePadding().fillMaxSize().padding(12.dp),
            )
            loaded.error != null -> ErrorState(loaded.error!!, onRetry = { scope.launch { loaded.load() } }, Modifier.padding(padding))
            else -> LoadingState(Modifier.padding(padding))
        }
    }
}

// MARK: - Databases

@Composable
fun OcdDatabasesScreen(serviceId: String) {
    val nav = LocalPaneNav.current
    val data = rememberLoadable(serviceId) { Api.ocdDatabases(serviceId) }
    val actions = rememberActions()
    var pendingDelete by remember { mutableStateOf<OcdDatabase?>(null) }
    var rotated by remember { mutableStateOf<OcdDatabase?>(null) }

    LaunchedEffect(data) { Changes.ocd.collect { data.load() } }

    PaneScaffold(
        title = tr(R.string.databases),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.push(Screen.AddDatabase(serviceId)) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.add_database)) },
            )
        },
    ) { padding ->
        LoadableList(
            data, padding,
            isEmpty = { it.databases.isEmpty() },
            empty = { EmptyState(Icons.Outlined.Storage, tr(R.string.no_databases), tr(R.string.create_a_database_for_this_app)) },
        ) { value ->
            section(null, key = "dbs") {
                value.databases.forEach { db ->
                    item(key = db.id) {
                        ListItem(
                            supportingContent = {
                                Column {
                                    Text(tr(R.string.user_x_remote_x, db.username, db.remote.ifEmpty { "%" }))
                                    if (db.host.isNotEmpty()) Text(tr(R.string.host_x, db.host), style = MaterialTheme.typography.bodySmall)
                                }
                            },
                            trailingContent = {
                                if (actions.busy == db.id) {
                                    CircularProgressIndicator(Modifier.padding(12.dp))
                                } else {
                                    RowMenu(
                                        listOf(
                                            MenuEntry(tr(R.string.rotate_password), Icons.Outlined.Key) {
                                                actions.run(db.id, onSuccess = { rotated = db }) { Api.ocdResetDatabasePassword(serviceId, db.id) }
                                            },
                                            MenuEntry(tr(R.string.delete), Icons.Outlined.Delete, destructive = true) { pendingDelete = db },
                                        ),
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) { Text(db.database, fontFamily = FontFamily.Monospace) }
                    }
                }
            }
        }
    }

    pendingDelete?.let { db ->
        ConfirmDialog(
            title = tr(R.string.delete_x, db.database),
            text = tr(R.string.all_data_in_this_database_is),
            confirmLabel = tr(R.string.delete),
            onConfirm = { actions.run(db.id, success = tr(R.string.database_deleted), onSuccess = { data.load() }) { Api.ocdDeleteDatabase(serviceId, db.id) } },
            onDismiss = { pendingDelete = null },
        )
    }
    rotated?.let { db ->
        AlertDialog(
            onDismissRequest = { rotated = null },
            title = { Text(tr(R.string.password_rotated)) },
            text = { Text(tr(R.string.the_password_for_x_was_changed, db.database)) },
            confirmButton = { TextButton(onClick = { rotated = null }) { Text(tr(R.string.ok)) } },
        )
    }
}

@Composable
fun AddDatabaseScreen(serviceId: String) {
    val nav = LocalPaneNav.current
    val actions = rememberActions()
    val hosts = rememberLoadable(serviceId, "hosts") { Api.ocdDatabases(serviceId).hosts }
    var name by rememberSaveable { mutableStateOf("") }
    var remote by rememberSaveable { mutableStateOf("%") }
    var hostId by rememberSaveable { mutableStateOf<Int?>(null) }
    val hostList = hosts.value.orEmpty()

    FormScaffold(
        title = tr(R.string.new_database),
        confirmLabel = tr(R.string.create),
        canConfirm = name.isNotBlank(),
        busy = actions.isBusy,
        onConfirm = {
            actions.run(success = tr(R.string.database_created), onSuccess = { Changes.ocd.tryEmit(Unit); nav.back() }) {
                Api.ocdCreateDatabase(serviceId, name.trim(), remote.trim().ifEmpty { "%" }, hostId ?: hostList.firstOrNull()?.id)
            }
        },
    ) {
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(tr(R.string.database_name)) },
            supportingText = { Text(tr(R.string.letters_numbers_and_underscores_up_to)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = remote,
            onValueChange = { remote = it },
            label = { Text(tr(R.string.allowed_connections)) },
            supportingText = { Text(tr(R.string.use_to_allow_any_host_or)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false),
            modifier = Modifier.fillMaxWidth(),
        )
        if (hostList.size > 1) {
            Text(tr(R.string.database_host), style = MaterialTheme.typography.titleSmall)
            hostList.forEach { host ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(selected = (hostId ?: hostList.first().id) == host.id, onClick = { hostId = host.id })
                    Text(host.name)
                }
            }
        }
    }
}

// MARK: - Logs

@Composable
fun OcdLogsScreen(serviceId: String) {
    val share = rememberShare()
    var logs by remember { mutableStateOf<OcdLogs?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }

    // Refreshes every 5 seconds while the screen is visible.
    LaunchedEffect(serviceId, attempt) {
        while (true) {
            try {
                logs = Api.ocdLogs(serviceId)
                error = null
            } catch (e: Exception) {
                e.rethrowIfCancelled()
                if (logs == null) error = e.userMessage
            }
            delay(5_000)
        }
    }

    PaneScaffold(
        title = tr(R.string.logs),
        actions = {
            val text = logs?.text.orEmpty()
            if (text.isNotEmpty()) {
                IconButton(onClick = { share(text, tr(R.string.logs)) }) { Icon(Icons.Outlined.Share, contentDescription = tr(R.string.share)) }
            }
        },
        bottomBar = {
            if (logs?.isLive == false && logs?.text?.isNotEmpty() == true) {
                Surface(tonalElevation = 2.dp) {
                    Footnote(tr(R.string.sample_output_live_logs_aren_t), Modifier.padding(vertical = 6.dp))
                }
            }
        },
    ) { padding ->
        val current = logs
        val failure = error
        when {
            current != null && current.text.isEmpty() -> EmptyState(
                Icons.AutoMirrored.Outlined.Notes, tr(R.string.no_output_yet), tr(R.string.the_container_hasn_t_written_any), Modifier.padding(padding),
            )
            current != null -> {
                val vertical = rememberScrollState()
                LaunchedEffect(current.text) { vertical.scrollTo(vertical.maxValue) }
                SelectionContainer(Modifier.padding(padding).fillMaxSize()) {
                    Text(
                        current.text,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.verticalScroll(vertical).horizontalScroll(rememberScrollState()).padding(16.dp),
                    )
                }
            }
            failure != null -> ErrorState(failure, onRetry = { error = null; attempt++ }, Modifier.padding(padding))
            else -> LoadingState(Modifier.padding(padding))
        }
    }
}

// MARK: - Version and updates

@Composable
fun OcdUpdatesScreen(serviceId: String) {
    val version = rememberLoadable(serviceId) { Api.ocdVersion(serviceId) }
    val actions = rememberActions()
    var confirm by remember { mutableStateOf(false) }

    PaneScaffold(tr(R.string.version_and_updates)) { padding ->
        LoadableList(version, padding) { info ->
            section(null, key = "version") {
                item { ValueRow(tr(R.string.installed), info.deployed ?: tr(R.string.unknown)) }
                item { ValueRow(tr(R.string.latest), info.latest ?: tr(R.string.unknown)) }
                info.note?.let { note -> item { Footnote(note) } }
            }
            if (info.updateAvailable) {
                section(null, key = "update", footer = tr(R.string.updating_restarts_the_app_and_can)) {
                    item { ActionRow(tr(R.string.update_now), Icons.Outlined.SystemUpdate, busy = actions.isBusy) { confirm = true } }
                }
            } else {
                section(null, key = "current") {
                    item {
                        ListItem(
                            leadingContent = { Icon(Icons.Outlined.CheckCircle, contentDescription = null) },
                            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        ) { Text(tr(R.string.you_re_up_to_date)) }
                    }
                }
            }
        }
    }

    if (confirm) {
        ConfirmDialog(
            title = tr(R.string.update_this_app),
            text = tr(R.string.the_app_restarts_during_the_update),
            confirmLabel = tr(R.string.i_have_a_backup_update),
            onConfirm = { actions.run(success = tr(R.string.update_started), onSuccess = { version.load() }) { Api.ocdUpdate(serviceId) } },
            onDismiss = { confirm = false },
        )
    }
}

// MARK: - Group

@Composable
fun OcdGroupPickerScreen(serviceId: String) = WithService(serviceId, tr(R.string.group)) { service ->
    val groups = rememberLoadable { Api.ocdGroups() }
    val actions = rememberActions()
    var selection by remember(service.id) { mutableStateOf(service.ocdGroupId) }

    fun assign(id: String?) {
        if (id == selection) return
        actions.run(id ?: "none", success = tr(R.string.group_updated), onSuccess = {
            selection = id
            Changes.ocd.tryEmit(Unit)
        }) { Api.ocdAssignGroup(service.id, id) }
    }

    PaneScaffold(tr(R.string.group)) { padding ->
        LoadableList(groups, padding) { list ->
            section(null, key = "groups", footer = tr(R.string.apps_in_the_same_group_share)) {
                item(key = "none") {
                    GroupChoice(tr(R.string.no_group), null, selected = selection == null, busy = actions.busy == "none") { assign(null) }
                }
                list.forEach { group ->
                    item(key = group.id) {
                        GroupChoice(
                            group.name,
                            group.targetNodeName?.let { tr(R.string.runs_on_x, it) },
                            selected = selection == group.id,
                            busy = actions.busy == group.id,
                        ) { assign(group.id) }
                    }
                }
            }
        }
    }
}

@Composable
private fun GroupChoice(title: String, subtitle: String?, selected: Boolean, busy: Boolean, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = {
            when {
                busy -> CircularProgressIndicator(Modifier.padding(4.dp))
                selected -> Icon(Icons.Outlined.Check, contentDescription = tr(R.string.selected), tint = MaterialTheme.colorScheme.primary)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { Text(title) }
}

// MARK: - Export

@Composable
fun OcdExportScreen(serviceId: String) {
    val share = rememberShare()
    val actions = rememberActions()
    var bundle by remember { mutableStateOf<JsonElement?>(null) }

    PaneScaffold(tr(R.string.export)) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 720.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                FormNote(
                    tr(R.string.generate_a_portable_docker_compose_bundle),
                )
                Button(
                    enabled = !actions.isBusy,
                    onClick = { actions.run { bundle = Api.ocdPortableBundle(serviceId) ?: error(tr(R.string.the_server_returned_no_bundle)) } },
                ) {
                    if (actions.isBusy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.Inventory2, contentDescription = null)
                    }
                    Text(if (bundle == null) tr(R.string.generate_bundle) else tr(R.string.regenerate_bundle), Modifier.padding(start = 8.dp))
                }

                bundle?.let { value ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { share(value.pretty, tr(R.string.export_bundle)) }) {
                            Icon(Icons.Outlined.Share, contentDescription = null)
                            Text(tr(R.string.share_bundle), Modifier.padding(start = 8.dp))
                        }
                        value["docker_compose_yml"].str?.let { compose ->
                            TextButton(onClick = { share(compose, "docker-compose.yml") }) { Text(tr(R.string.share_compose_file)) }
                        }
                    }
                    FormNote(tr(R.string.the_bundle_can_contain_environment_values))
                    value["docker_compose_yml"].str?.let { compose ->
                        Surface(tonalElevation = 1.dp, shape = MaterialTheme.shapes.medium) {
                            SelectionContainer {
                                Text(
                                    compose,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
