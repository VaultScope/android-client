package com.vaultscope.client.features.home

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PauseCircle
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.padding
import com.vaultscope.client.app.LocalAppState
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.DateParsing
import com.vaultscope.client.core.billing
import com.vaultscope.client.core.recentActivity
import com.vaultscope.client.core.relative
import com.vaultscope.client.core.services
import com.vaultscope.client.core.shortDate
import com.vaultscope.client.core.tickets
import com.vaultscope.client.model.ServiceKind
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.Changes
import com.vaultscope.client.ui.EmptyState
import com.vaultscope.client.ui.ErrorState
import com.vaultscope.client.ui.Footnote
import com.vaultscope.client.ui.ListDetailTab
import com.vaultscope.client.ui.LoadingState
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.RefreshableList
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.SelectableRow
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.color
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.merge

@Composable
fun HomeTab() {
    ListDetailTab(
        placeholder = { EmptyState(Icons.Outlined.Home, "Nothing selected", "Choose an item from your overview to see the details.") },
    ) { Dashboard() }
}

@Composable
private fun Dashboard() {
    val app = LocalAppState.current
    val nav = LocalPaneNav.current
    val scope = rememberCoroutineScope()
    val services = rememberLoadable { Api.services() }
    val tickets = rememberLoadable { Api.tickets() }
    val billing = rememberLoadable { Api.billing() }
    val activity = rememberLoadable { Api.recentActivity(5) }

    suspend fun reload() = coroutineScope {
        listOf(async { services.load() }, async { tickets.load() }, async { billing.load() }, async { activity.load() }).forEach { it.await() }
    }

    LaunchedEffect(Unit) {
        merge(Changes.services, Changes.tickets, Changes.billing).collect { reload() }
    }

    val firstName = app.profile?.name?.trim()?.split(" ")?.firstOrNull()?.takeIf { it.isNotEmpty() }
    PaneScaffold(firstName?.let { "Hello, $it" } ?: "Home", isDetail = false) { padding ->
        val serviceError = services.error
        when {
            !services.hasLoaded -> LoadingState(Modifier.padding(padding))
            services.value == null && serviceError != null -> ErrorState(serviceError, onRetry = { scope.launch { reload() } }, Modifier.padding(padding))
            else -> RefreshableList(padding, onRefresh = ::reload) {
                val active = services.value.orEmpty().filter { !it.isTerminated }
                val suspended = active.filter { it.isSuspended }
                val ending = active.filter { it.cancelAtPeriodEnd }
                val waiting = tickets.value.orEmpty().filter { it.awaitsCustomer }
                val summary = billing.value
                val overdue = summary?.overdueInvoices ?: 0

                if (overdue > 0 || suspended.isNotEmpty() || waiting.isNotEmpty() || ending.isNotEmpty()) {
                    section("Needs attention") {
                        if (summary != null && overdue > 0) {
                            item(key = "overdue") {
                                Attention(
                                    Icons.Outlined.Warning, MaterialTheme.colorScheme.error,
                                    if (overdue == 1) "1 overdue invoice" else "$overdue overdue invoices",
                                    "${summary.amountDue.formatted} due",
                                    selected = nav.selected == Screen.Invoices,
                                ) { nav.open(Screen.Invoices) }
                            }
                        }
                        suspended.forEach { service ->
                            item(key = "suspended:${service.id}") {
                                Attention(
                                    Icons.Outlined.PauseCircle, Tone.Warning.color, "${service.displayName} is suspended", "Open to see why",
                                    selected = nav.selected == Screen.ServiceDetail(service.id),
                                ) { nav.open(Screen.ServiceDetail(service.id)) }
                            }
                        }
                        waiting.forEach { ticket ->
                            item(key = "ticket:${ticket.id}") {
                                Attention(
                                    Icons.AutoMirrored.Outlined.Chat, MaterialTheme.colorScheme.primary, "Support is waiting for you", ticket.subject,
                                    selected = nav.selected == Screen.TicketDetail(ticket.id),
                                ) { nav.open(Screen.TicketDetail(ticket.id)) }
                            }
                        }
                        ending.forEach { service ->
                            item(key = "ending:${service.id}") {
                                Attention(
                                    Icons.Outlined.EventBusy, Tone.Warning.color, "${service.displayName} is ending",
                                    service.nextDue?.let { "Ends ${it.shortDate}" } ?: "Cancelled at the end of the period",
                                    selected = nav.selected == Screen.ServiceDetail(service.id),
                                ) { nav.open(Screen.ServiceDetail(service.id)) }
                            }
                        }
                    }
                }

                section("Services") {
                    if (active.isEmpty()) {
                        item { Footnote("You don't have any services yet. You can order from vaultscope.de.") }
                    }
                    ServiceKind.entries.forEach { kind ->
                        val matching = active.filter { it.kind == kind }
                        if (matching.isNotEmpty()) {
                            val running = matching.count { it.isRunning }
                            item(key = "kind:${kind.name}") {
                                ListItem(
                                    leadingContent = { Icon(kind.icon, contentDescription = null) },
                                    trailingContent = {
                                        Text(if (running == matching.size) "${matching.size}" else "$running of ${matching.size} running")
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                ) { Text(kind.pluralTitle) }
                            }
                        }
                    }
                }

                if (summary != null) {
                    section("Billing") {
                        item { ValueRow("Amount due", summary.amountDue.formatted) }
                        summary.nextCharge?.let { next -> item { ValueRow("Next charge", DateParsing.parse(next)?.shortDate ?: next) } }
                        item {
                            SelectableRow(
                                "Billing and invoices",
                                selected = nav.selected == Screen.Billing,
                                onClick = { nav.open(Screen.Billing) },
                            )
                        }
                    }
                }

                val entries = activity.value.orEmpty()
                if (entries.isNotEmpty()) {
                    section("Recent activity") {
                        entries.forEach { entry ->
                            item(key = "activity:${entry.id}") {
                                SelectableRow(
                                    entry.title,
                                    selected = false,
                                    onClick = { nav.open(Screen.Activity) },
                                    supporting = entry.createdAt?.let { date -> { Text(date.relative) } },
                                )
                            }
                        }
                        item { ActionRow("All activity") { nav.open(Screen.Activity) } }
                    }
                }
            }
        }
    }
}

@Composable
private fun Attention(icon: ImageVector, tint: Color, title: String, detail: String, selected: Boolean, onClick: () -> Unit) {
    SelectableRow(
        title,
        selected = selected,
        onClick = onClick,
        leading = { Icon(icon, contentDescription = null, tint = tint) },
        supporting = { Text(detail, maxLines = 1) },
    )
}
