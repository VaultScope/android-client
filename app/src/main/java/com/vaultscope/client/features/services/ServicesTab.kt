package com.vaultscope.client.features.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Dns
import androidx.compose.material.icons.outlined.Layers
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vaultscope.client.app.LocalAppState
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.services
import com.vaultscope.client.model.Product
import com.vaultscope.client.model.Service
import com.vaultscope.client.model.ServiceKind
import com.vaultscope.client.ui.Changes
import com.vaultscope.client.ui.EmptyState
import com.vaultscope.client.ui.ListDetailTab
import com.vaultscope.client.ui.LoadableList
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.SelectableRow
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

@Composable
fun ServicesTab() {
    ListDetailTab(
        placeholder = {
            EmptyState(Icons.Outlined.Dns, tr(R.string.select_a_service), tr(R.string.choose_a_service_from_the_list))
        },
    ) { ServicesList() }
}

@Composable
private fun ServicesList() {
    val app = LocalAppState.current
    val nav = LocalPaneNav.current
    val services = rememberLoadable { Api.services() }
    var query by rememberSaveable { mutableStateOf("") }
    var searching by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(services) { Changes.services.collect { services.load() } }

    PaneScaffold(
        title = tr(R.string.services),
        isDetail = false,
        actions = {
            IconButton(onClick = { searching = !searching; if (!searching) query = "" }) {
                Icon(if (searching) Icons.Outlined.Close else Icons.Outlined.Search, contentDescription = if (searching) tr(R.string.close_search) else tr(R.string.search))
            }
        },
    ) { padding ->
        LoadableList(
            services,
            padding,
            isEmpty = { it.isEmpty() },
            empty = { EmptyState(Icons.Outlined.Dns, tr(R.string.no_services_yet), tr(R.string.services_you_order_on_vaultscope_de)) },
        ) { list ->
            val q = query.trim().lowercase()
            val visible = if (q.isEmpty()) list else list.filter {
                it.displayName.lowercase().contains(q) || it.ip.contains(q) ||
                    it.hostname.lowercase().contains(q) || it.ocdTemplateSlug.orEmpty().lowercase().contains(q)
            }

            if (searching) {
                item(key = "search") {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text(tr(R.string.search_services)) },
                        leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }

            if (visible.isEmpty()) {
                item(key = "no-results") {
                    Text(
                        tr(R.string.no_services_match_x, query),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(24.dp),
                    )
                }
            }

            ServiceKind.entries.forEach { kind ->
                val ofKind = visible.filter { it.kind == kind }
                if (ofKind.isNotEmpty()) {
                    section(kind.pluralTitle, key = kind.name) {
                        items(ofKind, key = { it.id }) { service ->
                            ServiceRow(service, app.product(service), nav.selected == Screen.ServiceDetail(service.id)) {
                                nav.open(Screen.ServiceDetail(service.id))
                            }
                        }
                    }
                }
            }

            if (list.any { it.kind.isContainer } && q.isEmpty()) {
                section(tr(R.string.app_hosting), key = "hosting") {
                    item(key = "groups") {
                        SelectableRow(
                            tr(R.string.groups),
                            selected = nav.selected == Screen.OcdGroups,
                            onClick = { nav.open(Screen.OcdGroups) },
                            leading = { Icon(Icons.Outlined.Layers, contentDescription = null) },
                        )
                    }
                    item(key = "nodes") {
                        SelectableRow(
                            tr(R.string.nodes),
                            selected = nav.selected == Screen.OcdNodes,
                            onClick = { nav.open(Screen.OcdNodes) },
                            leading = { Icon(Icons.Outlined.AccountTree, contentDescription = null) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ServiceRow(service: Service, product: Product?, selected: Boolean, onClick: () -> Unit) {
    val detail = service.ip.ifEmpty { service.hostname.ifEmpty { product?.name.orEmpty() } }
    SelectableRow(
        service.displayName,
        selected = selected,
        onClick = onClick,
        leading = { Icon(service.kind.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        supporting = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusLabel(service.statusTitle, service.tone)
                if (detail.isNotEmpty()) Text("· $detail", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        },
    )
}
