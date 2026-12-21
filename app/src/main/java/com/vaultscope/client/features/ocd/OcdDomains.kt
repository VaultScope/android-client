package com.vaultscope.client.features.ocd

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Star
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import com.vaultscope.client.core.ocdCreateDomain
import com.vaultscope.client.core.ocdDeleteDomain
import com.vaultscope.client.core.ocdDomains
import com.vaultscope.client.core.ocdSetPrimaryDomain
import com.vaultscope.client.core.ocdVerifyDomain
import com.vaultscope.client.model.OcdDomain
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
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberCopy
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

@Composable
fun OcdDomainsScreen(serviceId: String, isGame: Boolean) {
    val nav = LocalPaneNav.current
    val overview = rememberLoadable(serviceId) { Api.ocdDomains(serviceId) }
    val actions = rememberActions()
    val copy = rememberCopy()
    var pendingDelete by remember { mutableStateOf<OcdDomain?>(null) }

    LaunchedEffect(overview) { Changes.ocd.collect { overview.load() } }

    PaneScaffold(
        title = if (isGame) tr(R.string.server_addresses) else tr(R.string.domains),
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.push(Screen.AddDomain(serviceId, overview.value?.subdomainBase ?: "vaultscope.dev")) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.add_domain)) },
            )
        },
    ) { padding ->
        LoadableList(
            overview, padding,
            isEmpty = { it.domains.isEmpty() },
            empty = { EmptyState(Icons.Outlined.Language, tr(R.string.no_domains), tr(R.string.add_a_vaultscope_subdomain_or_your)) },
        ) { data ->
            val footer = if (data.usedSubdomains != null && data.totalSubdomainLimit != null) {
                tr(R.string.x_of_x_subdomains_in_use, data.usedSubdomains, data.totalSubdomainLimit)
            } else {
                null
            }
            section(null, key = "domains", footer = footer) {
                items(data.domains, key = { it.id }) { domain ->
                    DomainRow(
                        domain,
                        busy = actions.busy == domain.id,
                        menu = buildList {
                            if (!domain.dnsVerified) {
                                add(MenuEntry(tr(R.string.verify_dns), Icons.Outlined.Verified) {
                                    actions.run(domain.id, success = tr(R.string.dns_checked), onSuccess = { overview.load() }) { Api.ocdVerifyDomain(domain.id) }
                                })
                            } else if (!domain.isPrimary) {
                                add(MenuEntry(tr(R.string.make_primary), Icons.Outlined.Star) {
                                    actions.run(domain.id, success = tr(R.string.primary_domain_updated), onSuccess = { overview.load() }) { Api.ocdSetPrimaryDomain(domain.id) }
                                })
                            }
                            add(MenuEntry(tr(R.string.copy), Icons.Outlined.ContentCopy) { copy(domain.domain, false) })
                            add(MenuEntry(tr(R.string.delete), Icons.Outlined.Delete, destructive = true) { pendingDelete = domain })
                        },
                    )
                }
            }
        }
    }

    pendingDelete?.let { domain ->
        ConfirmDialog(
            title = tr(R.string.delete_domain),
            text = if (isGame) tr(R.string.x_stops_pointing_to_this_server, domain.domain) else tr(R.string.x_stops_pointing_to_this_app, domain.domain),
            confirmLabel = tr(R.string.delete),
            onConfirm = { actions.run(domain.id, success = tr(R.string.domain_deleted), onSuccess = { overview.load() }) { Api.ocdDeleteDomain(domain.id) } },
            onDismiss = { pendingDelete = null },
        )
    }
}

@Composable
private fun DomainRow(domain: OcdDomain, busy: Boolean, menu: List<MenuEntry>) {
    ListItem(
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    StatusLabel(if (domain.dnsVerified) tr(R.string.verified) else tr(R.string.needs_dns_setup), if (domain.dnsVerified) Tone.Good else Tone.Warning)
                    if (domain.isPrimary) Text(tr(R.string.primary))
                    Text("· ${if (domain.isCustom) "Custom" else "Subdomain"}")
                }
                if (!domain.dnsVerified && domain.isCustom && domain.verificationName != null && domain.verificationValue != null) {
                    Text(tr(R.string.add_this_txt_record_at_your), style = MaterialTheme.typography.bodySmall)
                    Text("${domain.verificationName}\n${domain.verificationValue}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        trailingContent = {
            if (busy) CircularProgressIndicator(Modifier.padding(12.dp)) else RowMenu(menu)
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) {
        Text(domain.domain)
    }
}

@Composable
fun AddDomainScreen(serviceId: String, subdomainBase: String) {
    val nav = LocalPaneNav.current
    val actions = rememberActions()
    var custom by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("") }

    FormScaffold(
        title = tr(R.string.add_domain),
        confirmLabel = tr(R.string.add),
        canConfirm = name.isNotBlank(),
        busy = actions.isBusy,
        onConfirm = {
            actions.run(success = tr(R.string.domain_added), onSuccess = { Changes.ocd.tryEmit(Unit); nav.back() }) {
                Api.ocdCreateDomain(serviceId, name.trim().lowercase(), custom, port.trim().toIntOrNull())
            }
        },
    ) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            SegmentedButton(selected = !custom, onClick = { custom = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text(tr(R.string.subdomain)) }
            SegmentedButton(selected = custom, onClick = { custom = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text(tr(R.string.own_domain)) }
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text(if (custom) tr(R.string.domain) else tr(R.string.subdomain)) },
            placeholder = { Text(if (custom) "cloud.example.com" else "my-app") },
            suffix = if (custom) null else ({ Text(".$subdomainBase") }),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = port,
            onValueChange = { value -> port = value.filter(Char::isDigit) },
            label = { Text(tr(R.string.target_port_optional)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
        )
        FormNote(
            if (custom) {
                tr(R.string.you_ll_get_a_dns_record)
            } else {
                tr(R.string.your_app_will_be_reachable_at, name.trim().ifEmpty { "my-app" }, subdomainBase)
            },
        )
    }
}
