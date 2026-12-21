package com.vaultscope.client.features.support

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AddPhotoAlternate
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.vaultscope.client.core.Api
import com.vaultscope.client.core.ImagePreparation
import com.vaultscope.client.core.TicketStream
import com.vaultscope.client.core.attachmentUrl
import com.vaultscope.client.core.displayText
import com.vaultscope.client.core.reply
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.shortDateTime
import com.vaultscope.client.core.ticket
import com.vaultscope.client.core.uploadAttachment
import com.vaultscope.client.core.userMessage
import com.vaultscope.client.model.TicketMessage
import com.vaultscope.client.model.UploadedAttachment
import com.vaultscope.client.ui.Changes
import com.vaultscope.client.ui.ErrorState
import com.vaultscope.client.ui.LabeledRow
import com.vaultscope.client.ui.LoadingState
import com.vaultscope.client.ui.LocalMessenger
import com.vaultscope.client.ui.LocalPaneNav
import com.vaultscope.client.ui.PaneScaffold
import com.vaultscope.client.ui.Screen
import com.vaultscope.client.ui.SelectableRow
import com.vaultscope.client.ui.StatusLabel
import com.vaultscope.client.ui.ValueRow
import com.vaultscope.client.ui.rememberActions
import com.vaultscope.client.ui.rememberLoadable
import com.vaultscope.client.ui.section
import kotlinx.coroutines.launch
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

private const val MAX_ATTACHMENTS = 4

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TicketDetailScreen(id: String) {
    val detail = rememberLoadable(id) { Api.ticket(id) }
    val live = remember(id) { mutableStateListOf<TicketMessage>() }
    val scope = rememberCoroutineScope()
    val nav = LocalPaneNav.current
    val listState = rememberLazyListState()
    var refreshing by remember { mutableStateOf(false) }

    // Messages from support arrive over server-sent events while the ticket is open.
    LaunchedEffect(id) {
        TicketStream.messages(id).collect { message -> if (live.none { it.id == message.id }) live.add(message) }
    }

    val data = detail.value
    val messages = remember(data, live.size) {
        val loaded = data?.messages.orEmpty()
        val known = loaded.map { it.id }.toSet()
        (loaded + live.filter { it.id !in known }).sortedBy { it.createdAt }
    }
    LaunchedEffect(messages.size) { if (messages.isNotEmpty()) listState.animateScrollToItem(listState.layoutInfo.totalItemsCount.coerceAtLeast(1) - 1) }

    PaneScaffold(
        title = data?.ticket?.subject?.ifEmpty { null } ?: tr(R.string.ticket),
        bottomBar = {
            if (data != null) {
                if (data.ticket.isClosed) {
                    Surface(tonalElevation = 2.dp) {
                        Text(
                            tr(R.string.this_ticket_is_closed_open_a),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                        )
                    }
                } else {
                    Composer(id) { message ->
                        if (live.none { it.id == message.id }) live.add(message)
                        Changes.tickets.tryEmit(Unit)
                    }
                }
            }
        },
    ) { padding ->
        when {
            data != null -> PullToRefreshBox(
                isRefreshing = refreshing,
                onRefresh = {
                    scope.launch {
                        refreshing = true
                        detail.load()
                        refreshing = false
                    }
                },
                modifier = Modifier.padding(padding).fillMaxSize(),
            ) {
                LazyColumn(Modifier.fillMaxSize(), state = listState) {
                    val ticket = data.ticket
                    section(null, key = "info") {
                        item { LabeledRow(tr(R.string.status)) { StatusLabel(ticket.statusTitle, ticket.tone) } }
                        item { ValueRow(tr(R.string.priority), ticket.priority.displayText) }
                        if (ticket.number.isNotEmpty()) item { ValueRow(tr(R.string.ticket), ticket.number, monospace = true) }
                        data.relatedService?.let { service ->
                            item {
                                SelectableRow(
                                    service.displayName,
                                    selected = false,
                                    onClick = { nav.push(Screen.ServiceDetail(service.id)) },
                                    supporting = { Text(tr(R.string.related_service)) },
                                )
                            }
                        }
                    }
                    section(tr(R.string.conversation)) {
                        items(messages, key = { it.id }) { message -> MessageRow(message) }
                    }
                }
            }
            detail.error != null -> ErrorState(detail.error!!, onRetry = { scope.launch { detail.load() } }, Modifier.padding(padding))
            else -> LoadingState(Modifier.padding(padding))
        }
    }
}

@Composable
private fun MessageRow(message: TicketMessage) {
    val uri = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                message.authorTitle,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (message.isFromCustomer) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            Text(message.createdAt.shortDateTime, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        SelectionContainer { Text(message.content, style = MaterialTheme.typography.bodyLarge) }
        message.attachments.forEach { attachment ->
            val url = Api.attachmentUrl(attachment.url)
            if (attachment.isImage) {
                AsyncImage(
                    model = url,
                    contentDescription = attachment.filename,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.widthIn(max = 480.dp).heightIn(max = 280.dp).clip(MaterialTheme.shapes.medium),
                )
            } else {
                InputChip(
                    selected = false,
                    onClick = { uri.openUri(url) },
                    label = { Text(attachment.filename) },
                    leadingIcon = { Icon(Icons.Outlined.AttachFile, contentDescription = null, Modifier.size(18.dp)) },
                )
            }
        }
    }
}

@Composable
private fun Composer(ticketId: String, onSent: (TicketMessage) -> Unit) {
    val context = LocalContext.current
    val messenger = LocalMessenger.current
    val actions = rememberActions()
    val scope = rememberCoroutineScope()
    var reply by rememberSaveable(ticketId) { mutableStateOf("") }
    val attachments = remember(ticketId) { mutableStateListOf<UploadedAttachment>() }
    var uploading by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_ATTACHMENTS)) { uris ->
        val room = MAX_ATTACHMENTS - attachments.size
        val picked = uris.take(room)
        if (picked.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            uploading = true
            try {
                picked.forEach { uri ->
                    val jpeg = ImagePreparation.jpeg(context.contentResolver, uri)
                    if (jpeg == null) {
                        messenger.show(tr(R.string.that_photo_couldn_t_be_read))
                    } else {
                        val name = "photo-${attachments.size + 1}.jpg"
                        attachments.add(Api.uploadAttachment(ticketId, name, "image/jpeg", jpeg))
                    }
                }
            } catch (e: Exception) {
                e.rethrowIfCancelled()
                messenger.show(e.userMessage)
            } finally {
                uploading = false
            }
        }
    }

    val canSend = (reply.isNotBlank() || attachments.isNotEmpty()) && !actions.isBusy && !uploading

    Surface(tonalElevation = 2.dp) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 8.dp, vertical = 8.dp)) {
            if (attachments.isNotEmpty()) {
                Row(
                    Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    attachments.forEach { attachment ->
                        InputChip(
                            selected = false,
                            onClick = { attachments.remove(attachment) },
                            label = { Text(attachment.filename) },
                            trailingIcon = { Icon(Icons.Outlined.Close, contentDescription = tr(R.string.remove), Modifier.size(18.dp)) },
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(
                    enabled = !uploading && attachments.size < MAX_ATTACHMENTS,
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                ) {
                    if (uploading) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Outlined.AddPhotoAlternate, contentDescription = tr(R.string.attach_photo))
                    }
                }
                OutlinedTextField(
                    value = reply,
                    onValueChange = { reply = it },
                    placeholder = { Text(tr(R.string.reply)) },
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    modifier = Modifier.weight(1f),
                )
                FilledIconButton(
                    enabled = canSend,
                    onClick = {
                        val text = reply.trim().ifEmpty { tr(R.string.image_attached) }
                        val files = attachments.toList()
                        actions.run {
                            val message = Api.reply(ticketId, text, files)
                            reply = ""
                            attachments.clear()
                            onSent(message)
                        }
                    },
                ) {
                    if (actions.isBusy) {
                        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = tr(R.string.send_reply))
                    }
                }
            }
        }
    }
}
