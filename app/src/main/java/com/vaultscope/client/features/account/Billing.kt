package com.vaultscope.client.features.account

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Email
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.DateParsing
import com.vaultscope.client.core.activity
import com.vaultscope.client.core.addBillingEmail
import com.vaultscope.client.core.billing
import com.vaultscope.client.core.billingEmails
import com.vaultscope.client.core.deleteBillingEmail
import com.vaultscope.client.core.humanized
import com.vaultscope.client.core.invoicePdf
import com.vaultscope.client.core.invoices
import com.vaultscope.client.core.resendBillingEmail
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.shortDate
import com.vaultscope.client.core.shortDateTime
import com.vaultscope.client.core.userMessage
import com.vaultscope.client.model.ActivityEntry
import com.vaultscope.client.model.BillingSubscription
import com.vaultscope.client.model.Invoice
import com.vaultscope.client.ui.ActionRow
import com.vaultscope.client.ui.EmptyState
import com.vaultscope.client.ui.ErrorState
import com.vaultscope.client.ui.Footnote
import com.vaultscope.client.ui.LabeledRow
import com.vaultscope.client.ui.LoadableList
import com.vaultscope.client.ui.LoadingState
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.MenuEntry
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.RowMenu
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.TextInputDialog
import com.vaultscope.client.ui.Tone
import com.vaultscope.client.ui.color
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private const val BILLING_URL = "https://vaultscope.de/dashboard/profile/billing"

val Invoice.tone: Tone
    get() = when {
        isPaid -> Tone.Good
        isOverdue -> Tone.Bad
        isOpen -> Tone.Warning
        else -> Tone.Neutral
    }

// MARK: - Billing overview

@Composable
fun BillingScreen() {
    val nav = LocalPaneNav.current
    val uri = LocalUriHandler.current
    val billing = rememberLoadable { Api.billing() }

    PaneScaffold("Billing") { padding ->
        LoadableList(billing, padding) { summary ->
            if (summary.overdueInvoices > 0) {
                item(key = "overdue") {
                    ListItem(
                        leadingContent = { Icon(Icons.Outlined.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) {
                        Text(
                            if (summary.overdueInvoices == 1) "1 invoice is overdue" else "${summary.overdueInvoices} invoices are overdue",
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
            section("Overview") {
                item { ValueRow("Amount due", summary.amountDue.formatted) }
                if (!summary.balance.isZero) item { ValueRow("Balance", summary.balance.formatted) }
                summary.nextCharge?.let { next -> item { ValueRow("Next charge", DateParsing.parse(next)?.shortDate ?: next) } }
                summary.cardLast4?.let { last4 -> item { ValueRow("Card", "•••• $last4" + (summary.cardExpiry?.let { " · $it" } ?: "")) } }
                summary.vatId?.let { vat -> item { ValueRow("VAT ID", vat, monospace = true) } }
            }
            if (summary.subscriptions.isNotEmpty()) {
                section("Subscriptions") {
                    items(summary.subscriptions, key = { it.id }) { SubscriptionRow(it) }
                }
            }
            section(null, key = "links", footer = "Payments and payment methods are managed on vaultscope.de.") {
                item {
                    ActionRow(
                        "Invoices",
                        Icons.Outlined.Description,
                        supporting = if (summary.openInvoices > 0) "${summary.openInvoices} open" else null,
                    ) { nav.push(Screen.Invoices) }
                }
                item { ActionRow("Billing emails", Icons.Outlined.Email) { nav.push(Screen.BillingEmails) } }
            }
            section(null, key = "web") {
                item { ActionRow("Open billing on vaultscope.de", Icons.AutoMirrored.Outlined.OpenInNew) { uri.openUri(BILLING_URL) } }
            }
        }
    }
}

@Composable
private fun SubscriptionRow(subscription: BillingSubscription) {
    val date = subscription.nextDateValue?.shortDate ?: subscription.nextDate
    ListItem(
        supportingContent = {
            Text(
                if (subscription.cancelAtPeriodEnd) "Ends $date" else "Renews $date",
                color = if (subscription.cancelAtPeriodEnd) Tone.Warning.color else Color.Unspecified,
            )
        },
        trailingContent = { Text(subscription.price.formatted, style = MaterialTheme.typography.bodyLarge) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { Text(subscription.name) }
}

// MARK: - Invoices

@Composable
fun InvoicesScreen() {
    val nav = LocalPaneNav.current
    val invoices = rememberLoadable { Api.invoices() }

    PaneScaffold("Invoices") { padding ->
        LoadableList(
            invoices, padding,
            isEmpty = { it.isEmpty() },
            empty = { EmptyState(Icons.Outlined.Description, "No invoices", "Your invoices appear here.") },
        ) { list ->
            val sorted = list.sortedByDescending { it.issueDate }
            val open = sorted.filter { it.isOpen }
            val rest = sorted.filter { !it.isOpen }
            if (open.isNotEmpty()) section("Open") { items(open, key = { it.id }) { InvoiceRow(it) { nav.push(Screen.InvoiceDetail(it.id)) } } }
            if (rest.isNotEmpty()) {
                section(if (open.isEmpty()) "Invoices" else "Paid and other") {
                    items(rest, key = { it.id }) { InvoiceRow(it) { nav.push(Screen.InvoiceDetail(it.id)) } }
                }
            }
        }
    }
}

@Composable
private fun InvoiceRow(invoice: Invoice, onClick: () -> Unit) {
    ListItem(
        onClick = onClick,
        supportingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusLabel(invoice.status.humanized, invoice.tone)
                val date = if (invoice.isPaid) invoice.paidAt else invoice.dueDate
                date?.let { Text("· ${if (invoice.isPaid) "Paid" else "Due"} ${it.shortDate}") }
            }
        },
        trailingContent = { Text(invoice.total.formatted, style = MaterialTheme.typography.bodyLarge) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { Text(invoice.number, fontFamily = FontFamily.Monospace) }
}

@Composable
fun InvoiceDetailScreen(id: String) {
    val nav = LocalPaneNav.current
    val uri = LocalUriHandler.current
    val invoices = rememberLoadable(id) { Api.invoices() }
    val invoice = invoices.value?.firstOrNull { it.id == id }

    PaneScaffold(invoice?.number ?: "Invoice") { padding ->
        LoadableList(invoices, padding) { _ ->
            if (invoice == null) {
                item { EmptyState(Icons.Outlined.Description, "Invoice not found") }
                return@LoadableList
            }
            section(null, key = "dates") {
                item { LabeledRow("Status") { StatusLabel(invoice.status.humanized, invoice.tone) } }
                invoice.issueDate?.let { item { ValueRow("Issued", it.shortDate) } }
                invoice.dueDate?.let { item { ValueRow("Due", it.shortDate) } }
                invoice.paidAt?.let { item { ValueRow("Paid", it.shortDate) } }
            }
            section(null, key = "amounts") {
                item { ValueRow("Subtotal", invoice.subtotal.formatted) }
                if (invoice.taxAmount.isPositive) {
                    item { ValueRow("Tax (${invoice.taxRate.value.stripTrailingZeros().toPlainString()}%)", invoice.taxAmount.formatted) }
                }
                item {
                    LabeledRow("Total") { Text(invoice.total.formatted, fontWeight = FontWeight.SemiBold) }
                }
            }
            if (invoice.taxRegime.isNotEmpty() || invoice.notes.isNotEmpty()) {
                section("Notes") {
                    if (invoice.taxRegime.isNotEmpty()) item { Footnote(invoice.taxRegime.humanized) }
                    if (invoice.notes.isNotEmpty()) item { Footnote(invoice.notes, color = MaterialTheme.colorScheme.onSurface) }
                }
            }
            section(null, key = "pdf") {
                item { ActionRow("View PDF", Icons.Outlined.PictureAsPdf) { nav.push(Screen.InvoicePdf(invoice.id, invoice.number)) } }
            }
            if (invoice.isOpen) {
                section(null, key = "pay", footer = "Payments aren't available in the app.") {
                    item { ActionRow("Pay on vaultscope.de", Icons.AutoMirrored.Outlined.OpenInNew) { uri.openUri(BILLING_URL) } }
                }
            }
        }
    }
}

// MARK: - PDF

/** A downloaded invoice PDF in the app's cache, ready to render and share. */
private class InvoiceFile(val file: File, val pageCount: Int)

@Composable
fun InvoicePdfScreen(id: String, number: String) {
    val context = LocalContext.current
    val safeName = number.replace(Regex("[^A-Za-z0-9._-]"), "-").ifEmpty { "invoice" }
    val pdf = rememberLoadable(id, "pdf") {
        val bytes = Api.invoicePdf(id)
        withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "shared").apply { mkdirs() }
            val file = File(dir, "$safeName.pdf")
            file.writeBytes(bytes)
            val count = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { it.pageCount }
            }
            InvoiceFile(file, count)
        }
    }
    val scope = rememberCoroutineScope()

    PaneScaffold(
        title = number,
        actions = {
            pdf.value?.let { doc ->
                IconButton(onClick = {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", doc.file)
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(send, number))
                }) { Icon(Icons.Outlined.Share, contentDescription = "Share") }
            }
        },
    ) { padding ->
        val doc = pdf.value
        when {
            doc != null -> PdfPages(doc, Modifier.padding(padding))
            pdf.error != null -> ErrorState(pdf.error!!, onRetry = { scope.launch { pdf.load() } }, Modifier.padding(padding))
            else -> LoadingState(Modifier.padding(padding))
        }
    }
}

@Composable
private fun PdfPages(doc: InvoiceFile, modifier: Modifier) {
    val pages = remember(doc) { mutableStateListOf<Bitmap>() }
    LaunchedEffect(doc) {
        withContext(Dispatchers.IO) {
            ParcelFileDescriptor.open(doc.file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                PdfRenderer(fd).use { renderer ->
                    for (index in 0 until renderer.pageCount) {
                        renderer.openPage(index).use { page ->
                            // Render at 2x the page's point size: sharp on phones without huge bitmaps.
                            val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(AndroidColor.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            withContext(Dispatchers.Main) { pages.add(bitmap) }
                        }
                    }
                }
            }
        }
    }
    DisposableEffect(doc) { onDispose { pages.forEach(Bitmap::recycle) } }

    LazyColumn(
        modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainer),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(12.dp),
    ) {
        items(pages.size) { index ->
            val bitmap = pages[index]
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Page ${index + 1} of ${doc.pageCount}",
                contentScale = ContentScale.FillWidth,
                modifier = Modifier.widthIn(max = 840.dp).fillMaxWidth(),
            )
        }
        if (pages.size < doc.pageCount) item { CircularProgressIndicator(Modifier.padding(24.dp)) }
    }
}

// MARK: - Billing emails

@Composable
fun BillingEmailsScreen() {
    val emails = rememberLoadable { Api.billingEmails() }
    val actions = rememberActions()
    var adding by remember { mutableStateOf(false) }

    PaneScaffold(
        title = "Billing emails",
        actions = { IconButton(onClick = { adding = true }) { Icon(Icons.Outlined.Add, contentDescription = "Add email") } },
    ) { padding ->
        LoadableList(emails, padding) { list ->
            section(null, key = "emails", footer = "Invoices are also sent to these addresses once they're verified.") {
                if (list.isEmpty()) item { Footnote("No additional addresses") }
                items(list, key = { it.id }) { email ->
                    ListItem(
                        supportingContent = {
                            StatusLabel(if (email.verified) "Verified" else "Awaiting verification", if (email.verified) Tone.Good else Tone.Warning)
                        },
                        trailingContent = {
                            if (actions.busy == email.id) {
                                CircularProgressIndicator(Modifier.padding(12.dp))
                            } else {
                                RowMenu(
                                    buildList {
                                        if (!email.verified) {
                                            add(MenuEntry("Resend verification", Icons.AutoMirrored.Outlined.Send) {
                                                actions.run(email.id, success = "Verification link sent to ${email.email}") { Api.resendBillingEmail(email.id) }
                                            })
                                        }
                                        add(MenuEntry("Delete", Icons.Outlined.Delete, destructive = true) {
                                            actions.run(email.id, success = "Removed", onSuccess = { emails.load() }) { Api.deleteBillingEmail(email.id) }
                                        })
                                    },
                                )
                            }
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                    ) { Text(email.email) }
                }
            }
        }
    }

    if (adding) {
        TextInputDialog(
            title = "Add billing email",
            label = "Email",
            confirmLabel = "Add",
            message = "We'll send a verification link to this address.",
            keyboardType = KeyboardType.Email,
            onConfirm = { address ->
                actions.run(success = "A verification link was sent to $address", onSuccess = { emails.load() }) { Api.addBillingEmail(address) }
            },
            onDismiss = { adding = false },
        )
    }
}

// MARK: - Activity

@OptIn(FlowPreview::class)
@Composable
fun ActivityScreen() {
    val items = remember { mutableStateListOf<ActivityEntry>() }
    var page by remember { mutableStateOf(1) }
    var totalPages by remember { mutableStateOf(1) }
    var loading by remember { mutableStateOf(false) }
    var loaded by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var search by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    suspend fun load(requested: Int, reset: Boolean) {
        if (loading && !reset) return
        loading = true
        try {
            val result = Api.activity(requested, search.trim().ifEmpty { null })
            if (reset) items.clear()
            items.addAll(result.items)
            page = result.page
            totalPages = result.totalPages
            error = null
        } catch (e: Exception) {
            e.rethrowIfCancelled()
            error = e.userMessage
        } finally {
            loading = false
            loaded = true
        }
    }

    LaunchedEffect(Unit) {
        load(1, reset = true)
        snapshotFlow { search }.drop(1).debounce(350).collect { load(1, reset = true) }
    }
    // Loads the next page when the end of the list comes into view.
    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }.collect { last ->
            if (last != null && last >= items.size - 3 && page < totalPages && !loading) load(page + 1, reset = false)
        }
    }

    PaneScaffold("Activity") { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            OutlinedTextField(
                value = search,
                onValueChange = { search = it },
                placeholder = { Text("Search activity") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            )
            val failure = error
            when {
                !loaded -> LoadingState()
                failure != null && items.isEmpty() -> ErrorState(failure, onRetry = { scope.launch { load(1, reset = true) } })
                items.isEmpty() -> EmptyState(Icons.Outlined.History, "No activity")
                else -> LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    items(items, key = { it.id }) { entry -> ActivityRow(entry) }
                    if (loading) item { Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.Center) { CircularProgressIndicator() } }
                }
            }
        }
    }
}

@Composable
fun ActivityRow(entry: ActivityEntry) {
    ListItem(
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (entry.detail.isNotEmpty()) Text(entry.detail, maxLines = 3)
                val meta = listOfNotNull(entry.category.takeIf { it.isNotEmpty() }?.humanized, entry.createdAt?.shortDateTime).joinToString(" · ")
                if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    ) { Text(entry.title) }
}
