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
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

@Composable
fun HomeTab() {
    ListDetailTab(
        placeholder = { EmptyState(Icons.Outlined.Home, tr(R.string.nothing_selected), tr(R.string.choose_an_item_from_your_overview)) },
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
    PaneScaffold(firstName?.let { tr(R.string.hello_x, it) } ?: tr(R.string.home), isDetail = false) { padding ->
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
                    section(tr(R.string.needs_attention)) {
                        if (summary != null && overdue > 0) {
                            item(key = "overdue") {
                                Attention(
                                    Icons.Outlined.Warning, MaterialTheme.colorScheme.error,
                                    if (overdue == 1) tr(R.string.n1_overdue_invoice) else tr(R.string.x_overdue_invoices, overdue),
                                    tr(R.string.x_due, summary.amountDue.formatted),
                                    selected = nav.selected == Screen.Invoices,
                                ) { nav.open(Screen.Invoices) }
                            }
                        }
                        suspended.forEach { service ->
                            item(key = "suspended:${service.id}") {
                                Attention(
                                    Icons.Outlined.PauseCircle, Tone.Warning.color, tr(R.string.x_is_suspended, service.displayName), tr(R.string.open_to_see_why),
                                    selected = nav.selected == Screen.ServiceDetail(service.id),
                                ) { nav.open(Screen.ServiceDetail(service.id)) }
                            }
                        }
                        waiting.forEach { ticket ->
                            item(key = "ticket:${ticket.id}") {
                                Attention(
                                    Icons.AutoMirrored.Outlined.Chat, MaterialTheme.colorScheme.primary, tr(R.string.support_is_waiting_for_you), ticket.subject,
                                    selected = nav.selected == Screen.TicketDetail(ticket.id),
                                ) { nav.open(Screen.TicketDetail(ticket.id)) }
                            }
                        }
                        ending.forEach { service ->
                            item(key = "ending:${service.id}") {
                                Attention(
                                    Icons.Outlined.EventBusy, Tone.Warning.color, tr(R.string.x_is_ending, service.displayName),
                                    service.nextDue?.let { tr(R.string.ends_x, it.shortDate) } ?: tr(R.string.cancelled_at_the_end_of_the),
                                    selected = nav.selected == Screen.ServiceDetail(service.id),
                                ) { nav.open(Screen.ServiceDetail(service.id)) }
                            }
                        }
                    }
                }

                section(tr(R.string.services)) {
                    if (active.isEmpty()) {
                        item { Footnote(tr(R.string.you_don_t_have_any_services)) }
                    }
                    ServiceKind.entries.forEach { kind ->
                        val matching = active.filter { it.kind == kind }
                        if (matching.isNotEmpty()) {
                            val running = matching.count { it.isRunning }
                            item(key = "kind:${kind.name}") {
                                ListItem(
                                    leadingContent = { Icon(kind.icon, contentDescription = null) },
                                    trailingContent = {
                                        Text(if (running == matching.size) "${matching.size}" else tr(R.string.x_of_x_running, running, matching.size))
                                    },
                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                ) { Text(kind.pluralTitle) }
                            }
                        }
                    }
                }

                if (summary != null) {
                    section(tr(R.string.billing)) {
                        item { ValueRow(tr(R.string.amount_due), summary.amountDue.formatted) }
                        summary.nextCharge?.let { next -> item { ValueRow(tr(R.string.next_charge), DateParsing.parse(next)?.shortDate ?: next) } }
                        item {
                            SelectableRow(
                                tr(R.string.billing_and_invoices),
                                selected = nav.selected == Screen.Billing,
                                onClick = { nav.open(Screen.Billing) },
                            )
                        }
                    }
                }

                val entries = activity.value.orEmpty()
                if (entries.isNotEmpty()) {
                    section(tr(R.string.recent_activity)) {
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
                        item { ActionRow(tr(R.string.all_activity)) { nav.open(Screen.Activity) } }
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
