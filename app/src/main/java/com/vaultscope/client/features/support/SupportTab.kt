package com.vaultscope.client.features.support

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.SupportAgent
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.unit.dp
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.createTicket
import com.vaultscope.client.core.relative
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.services
import com.vaultscope.client.core.tickets
import com.vaultscope.client.model.Ticket
import com.vaultscope.client.ui.Changes
import com.vaultscope.client.ui.EmptyState
import com.vaultscope.client.ui.FormNote
import com.vaultscope.client.ui.FormScaffold
import com.vaultscope.client.ui.ListDetailTab
import com.vaultscope.client.ui.LoadableList
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.SelectableRow
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

val Ticket.tone: Tone
    get() = when {
        isClosed -> Tone.Neutral
        awaitsCustomer -> Tone.Warning
        else -> Tone.Good
    }

@Composable
fun SupportTab() {
    ListDetailTab(
        placeholder = {
            EmptyState(Icons.Outlined.SupportAgent, tr(R.string.select_a_ticket), tr(R.string.choose_a_ticket_to_read_and))
        },
    ) { TicketList() }
}

@Composable
private fun TicketList() {
    val nav = LocalPaneNav.current
    val tickets = rememberLoadable { Api.tickets() }
    LaunchedEffect(tickets) { Changes.tickets.collect { tickets.load() } }

    PaneScaffold(
        title = tr(R.string.support),
        isDetail = false,
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nav.open(Screen.NewTicket) },
                icon = { Icon(Icons.Outlined.Add, contentDescription = null) },
                text = { Text(tr(R.string.new_ticket)) },
            )
        },
    ) { padding ->
        LoadableList(
            tickets, padding,
            isEmpty = { it.isEmpty() },
            empty = { EmptyState(Icons.Outlined.SupportAgent, tr(R.string.no_tickets), tr(R.string.need_help_open_a_ticket_and)) },
        ) { list ->
            val open = list.filter { !it.isClosed }.sortedByDescending { it.updatedAt ?: it.createdAt }
            val closed = list.filter { it.isClosed }.sortedByDescending { it.updatedAt ?: it.createdAt }
            listOf(tr(R.string.open) to open, tr(R.string.closed) to closed).forEach { (title, group) ->
                if (group.isNotEmpty()) {
                    section(title) {
                        items(group, key = { it.id }) { ticket ->
                            SelectableRow(
                                ticket.subject.ifEmpty { tr(R.string.ticket_x, ticket.number) },
                                selected = nav.selected == Screen.TicketDetail(ticket.id),
                                onClick = { nav.open(Screen.TicketDetail(ticket.id)) },
                                supporting = {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        StatusLabel(ticket.statusTitle, ticket.tone)
                                        (ticket.updatedAt ?: ticket.createdAt)?.let { Text("· ${it.relative}") }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

private val categories get() = listOf("support" to tr(R.string.support), "abuse" to tr(R.string.abuse_report), "dmca" to "DMCA")
private val priorities get() = listOf("low" to tr(R.string.low), "normal" to tr(R.string.normal), "high" to tr(R.string.high), "critical" to tr(R.string.critical))

@Composable
fun NewTicketScreen() {
    val nav = LocalPaneNav.current
    val actions = rememberActions()
    val services = rememberLoadable {
        try {
            Api.services().filter { !it.isTerminated }
        } catch (e: Exception) {
            e.rethrowIfCancelled()
            emptyList()
        }
    }
    var subject by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf("support") }
    var priority by rememberSaveable { mutableStateOf("normal") }
    var serviceId by rememberSaveable { mutableStateOf<String?>(null) }

    FormScaffold(
        title = tr(R.string.new_ticket),
        confirmLabel = tr(R.string.submit),
        canConfirm = subject.isNotBlank() && message.isNotBlank(),
        busy = actions.isBusy,
        onConfirm = {
            actions.run(success = tr(R.string.ticket_created)) {
                val ticket = Api.createTicket(subject.trim(), message.trim(), category, priority, serviceId)
                Changes.tickets.tryEmit(Unit)
                nav.open(Screen.TicketDetail(ticket.id))
            }
        },
    ) {
        OutlinedTextField(
            subject, { subject = it },
            label = { Text(tr(R.string.subject)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth(),
        )
        Choice(tr(R.string.category), categories, category) { category = it }
        Choice(tr(R.string.priority), priorities, priority) { priority = it }
        val list = services.value.orEmpty()
        if (list.isNotEmpty()) {
            Choice(
                tr(R.string.related_service),
                listOf<Pair<String?, String>>(null to tr(R.string.none)) + list.map { it.id to it.displayName },
                serviceId,
            ) { serviceId = it }
        }
        OutlinedTextField(
            message, { message = it },
            label = { Text(tr(R.string.message)) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            modifier = Modifier.fillMaxWidth().heightIn(min = 180.dp),
        )
        FormNote(tr(R.string.you_can_attach_screenshots_after_the))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Choice(label: String, options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }) {
        OutlinedTextField(
            value = options.firstOrNull { it.first == selected }?.second.orEmpty(),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (value, title) ->
                DropdownMenuItem(text = { Text(title) }, onClick = { onSelect(value); expanded = false })
            }
        }
    }
}
