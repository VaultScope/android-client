package com.vaultscope.client.features.services

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EventBusy
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.RestartAlt
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.vaultscope.client.core.humanized
import com.vaultscope.client.core.shortDate
import com.vaultscope.client.model.PowerAction
import com.vaultscope.client.model.Product
import com.vaultscope.client.model.Service
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.ConfirmDialog
import com.vaultscope.client.ui.Footnote
import com.vaultscope.client.ui.LabeledRow
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.TextInputDialog
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.section

val Service.tone: Tone
    get() = when {
        isEnding -> Tone.Warning
        status == "running" || status == "active" -> Tone.Good
        status == "suspended" -> Tone.Warning
        status == "terminated" -> Tone.Bad
        else -> Tone.Neutral
    }

/** The common facts about a service. */
fun LazyListScope.serviceInfoSection(service: Service, product: Product?) {
    section("Details") {
        item { LabeledRow("Status") { StatusLabel(service.statusTitle, service.tone) } }
        if (product != null) item { ValueRow("Plan", product.name) }
        if (service.ip.isNotEmpty()) item { ValueRow("IP address", service.ip, monospace = true) }
        if (service.hostname.isNotEmpty()) item { ValueRow("Hostname", service.hostname, monospace = true) }
        if (service.price.isPositive) item { ValueRow("Price", service.price.formatted) }
        service.nextDue?.let { due -> item { ValueRow(if (service.cancelAtPeriodEnd) "Ends" else "Next renewal", due.shortDate) } }
        if (service.isTrial) service.trialEndsAt?.let { ends -> item { ValueRow("Trial ends", ends.shortDate) } }
        if (service.orderState.isNotEmpty() && service.orderState != "active") item { ValueRow("Order", service.orderState.humanized) }
        service.orderStateNote?.let { note -> item { Footnote(note) } }
        service.createdAt?.let { created -> item { ValueRow("Created", created.shortDate) } }
    }
}

fun LazyListScope.specificationsSection(rows: List<Pair<String, String>>) {
    if (rows.isEmpty()) return
    section("Specifications") {
        rows.forEach { (label, value) -> item(key = "spec:$label") { ValueRow(label, value) } }
    }
}

/** Start, restart, stop and force stop. Stopping actions ask first. */
fun LazyListScope.powerSection(canStart: Boolean, canStop: Boolean, busy: PowerAction?, onAction: (PowerAction) -> Unit) {
    section("Power") {
        item { PowerButtons(canStart, canStop, busy, onAction) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PowerButtons(canStart: Boolean, canStop: Boolean, busy: PowerAction?, onAction: (PowerAction) -> Unit) {
    var pending by remember { mutableStateOf<PowerAction?>(null) }
    FlowRow(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PowerAction.entries.forEach { action ->
            val enabled = busy == null && if (action == PowerAction.Start) canStart else canStop
            val icon = when (action) {
                PowerAction.Start -> Icons.Outlined.PlayArrow
                PowerAction.Restart -> Icons.Outlined.RestartAlt
                PowerAction.Stop -> Icons.Outlined.Stop
                PowerAction.Kill -> Icons.Outlined.Bolt
            }
            val onClick = {
                if (action == PowerAction.Stop || action == PowerAction.Kill) pending = action else onAction(action)
            }
            val label: @Composable () -> Unit = {
                if (busy == action) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Icon(icon, contentDescription = null, Modifier.size(18.dp))
                }
                Text(action.title, Modifier.padding(start = 8.dp))
            }
            if (action == PowerAction.Kill) {
                OutlinedButton(
                    onClick = onClick,
                    enabled = enabled,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) { label() }
            } else {
                FilledTonalButton(onClick = onClick, enabled = enabled) { label() }
            }
        }
    }

    pending?.let { action ->
        ConfirmDialog(
            title = if (action == PowerAction.Kill) "Force stop?" else "Stop?",
            text = if (action == PowerAction.Kill) {
                "This cuts power immediately and can cause data loss."
            } else {
                "The service shuts down gracefully and stays stopped until you start it again."
            },
            confirmLabel = action.title,
            onConfirm = { onAction(action) },
            onDismiss = { pending = null },
        )
    }
}

/** Rename, cancel and delete. */
fun LazyListScope.lifecycleSection(controller: ServiceController) {
    val service = controller.service
    val footer = if (service.isEnding) {
        service.nextDue?.let { "This service is cancelled and ends on ${it.shortDate}. You can keep it until then." }
            ?: "This service is cancelled and ends at the end of the billing period."
    } else {
        null
    }
    section("Manage", key = "lifecycle", footer = footer) {
        item { LifecycleRows(controller) }
    }
}

@Composable
private fun LifecycleRows(controller: ServiceController) {
    val service = controller.service
    var showRename by remember { mutableStateOf(false) }
    var showCancel by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }

    ActionRow("Rename", Icons.Outlined.Edit, enabled = !controller.isWorking) { showRename = true }
    when {
        service.isEnding -> ActionRow("Keep this service", Icons.AutoMirrored.Outlined.Undo, enabled = !controller.isWorking) { controller.uncancel() }
        !service.isTerminated -> ActionRow("Cancel service…", Icons.Outlined.EventBusy, destructive = true, enabled = !controller.isWorking) { showCancel = true }
    }
    ActionRow("Delete service…", Icons.Outlined.Delete, destructive = true, enabled = !controller.isWorking) { showDelete = true }

    if (showRename) {
        TextInputDialog(
            title = "Rename service",
            label = "Name",
            initial = service.name,
            onConfirm = controller::rename,
            onDismiss = { showRename = false },
        )
    }
    if (showCancel) {
        AlertDialog(
            onDismissRequest = { showCancel = false },
            title = { Text("Cancel service") },
            text = { Text("Cancelling at the end of the period keeps the service running until it's due. Cancelling immediately ends it now.") },
            confirmButton = {
                TextButton(onClick = { showCancel = false; controller.cancel(immediately = false) }) { Text("At end of period") }
                TextButton(onClick = { showCancel = false; controller.cancel(immediately = true) }) {
                    Text("Immediately", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { showCancel = false }) { Text("Keep") } },
        )
    }
    if (showDelete) {
        ConfirmDialog(
            title = "Delete ${service.displayName}?",
            text = "The service and its data are permanently deleted. This can't be undone.",
            confirmLabel = "Delete",
            onConfirm = controller::delete,
            onDismiss = { showDelete = false },
        )
    }
}
