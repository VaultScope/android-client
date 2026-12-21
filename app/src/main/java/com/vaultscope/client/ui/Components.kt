package com.vaultscope.client.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.userMessage
import kotlinx.coroutines.launch
import com.vaultscope.client.R
import com.vaultscope.client.core.tr

// MARK: - Status

/** A status as a coloured dot plus text. */
@Composable
fun StatusLabel(title: String, tone: Tone, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(8.dp).background(tone.color, CircleShape))
        Text(title)
    }
}

// MARK: - List structure

/** A list section: a header in the primary colour, its rows, and an optional explanatory footer. */
fun LazyListScope.section(
    title: String?,
    key: String? = title,
    footer: String? = null,
    content: LazyListScope.() -> Unit,
) {
    if (title != null) {
        item(key = "header:$key") { SectionHeader(title) }
    } else {
        item(key = "spacer:$key") { Spacer(Modifier.height(8.dp)) }
    }
    content()
    if (footer != null) item(key = "footer:$key") { Footnote(footer) }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp),
    )
}

@Composable
fun Footnote(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = color,
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    )
}

/** A label and a value. Long-press copies the value. */
@Composable
fun ValueRow(label: String, value: String, monospace: Boolean = false, sensitive: Boolean = false) {
    val copy = rememberCopy()
    ListItem(
        onClick = {},
        onLongClick = { copy(value, sensitive) },
        onLongClickLabel = tr(R.string.copy),
        overlineContent = { Text(label) },
        colors = transparentColors(),
    ) {
        Text(value, fontFamily = if (monospace) FontFamily.Monospace else null, letterSpacing = if (monospace) 0.sp else TextUnit.Unspecified)
    }
}

/** A label and arbitrary trailing content, such as a status. */
@Composable
fun LabeledRow(label: String, content: @Composable () -> Unit) {
    ListItem(overlineContent = { Text(label) }, colors = transparentColors(), content = content)
}

/** A secret shown masked until revealed. It's fetched on demand and copied as sensitive content. */
@Composable
fun SecretRow(label: String, load: suspend () -> String?) {
    var secret by remember { mutableStateOf<String?>(null) }
    var revealed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current
    val copy = rememberCopy()

    suspend fun fetch(): String? {
        secret?.let { return it }
        loading = true
        return try {
            load().also { secret = it }
        } catch (e: Exception) {
            e.rethrowIfCancelled()
            messenger.show(e.userMessage)
            null
        } finally {
            loading = false
        }
    }

    ListItem(
        onClick = {},
        onLongClick = { scope.launch { fetch()?.let { copy(it, true) } } },
        onLongClickLabel = tr(R.string.copy),
        overlineContent = { Text(label) },
        colors = transparentColors(),
        trailingContent = {
            if (loading) {
                CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
            } else {
                IconButton(onClick = {
                    if (revealed) revealed = false else scope.launch { if (fetch() != null) revealed = true }
                }) {
                    Icon(
                        if (revealed) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                        contentDescription = if (revealed) tr(R.string.hide_x, label) else tr(R.string.show_x, label),
                    )
                }
            }
        },
    ) {
        Text(if (revealed) secret ?: tr(R.string.not_available) else "••••••••••", fontFamily = FontFamily.Monospace)
    }
}

/** A tappable row that performs an action or opens a screen. */
@Composable
fun ActionRow(
    text: String,
    icon: ImageVector? = null,
    supporting: String? = null,
    destructive: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val color = when {
        !enabled -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
        destructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    ListItem(
        onClick = onClick,
        enabled = enabled && !busy,
        supportingContent = supporting?.let { { Text(it) } },
        leadingContent = icon?.let {
            { Icon(it, contentDescription = null, tint = if (destructive && enabled) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.38f)) }
        },
        trailingContent = when {
            busy -> ({ CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) })
            else -> trailing
        },
        colors = transparentColors(),
    ) {
        Text(text, color = color)
    }
}

/** A row in a list pane; the row whose screen is open in the detail pane is shown selected. */
@Composable
fun SelectableRow(
    headline: String,
    selected: Boolean,
    onClick: () -> Unit,
    supporting: (@Composable () -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    ListItem(
        selected = selected,
        onClick = onClick,
        leadingContent = leading,
        trailingContent = trailing,
        supportingContent = supporting,
        colors = transparentColors(),
    ) {
        Text(headline, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun transparentColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

/** A password field that hides its text, with the keyboard's action submitting it. */
@Composable
fun PasswordField(
    state: TextFieldState,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    supportingText: String? = null,
    imeAction: ImeAction = ImeAction.Done,
    onSubmit: () -> Unit = {},
) {
    OutlinedSecureTextField(
        state = state,
        label = { Text(label) },
        enabled = enabled,
        supportingText = supportingText?.let { { Text(it) } },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = imeAction),
        onKeyboardAction = { onSubmit() },
        modifier = modifier.fillMaxWidth(),
    )
}

// MARK: - States

@Composable
fun LoadingState(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
}

@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String? = null,
    modifier: Modifier = Modifier,
    action: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 420.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            if (description != null) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            action?.invoke()
        }
    }
}

@Composable
fun ErrorState(message: String, onRetry: () -> Unit, modifier: Modifier = Modifier) {
    EmptyState(
        icon = Icons.Outlined.CloudOff,
        title = tr(R.string.couldn_t_load),
        description = message,
        modifier = modifier,
    ) {
        FilledTonalButton(onClick = onRetry) { Text(tr(R.string.try_again)) }
    }
}

// MARK: - Dialogs

@Composable
fun ConfirmDialog(
    title: String,
    text: String?,
    confirmLabel: String,
    destructive: Boolean = true,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = text?.let { { Text(it) } },
        confirmButton = {
            TextButton(onClick = { onDismiss(); onConfirm() }) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

@Composable
fun TextInputDialog(
    title: String,
    label: String,
    initial: String = "",
    confirmLabel: String = tr(R.string.save),
    message: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (message != null) Text(message)
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text(label) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                )
            }
        },
        confirmButton = {
            TextButton(enabled = text.isNotBlank(), onClick = { onDismiss(); onConfirm(text.trim()) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr(R.string.cancel)) } },
    )
}

// MARK: - Clipboard and sharing

/** Copies text; secrets are marked sensitive so Android hides them in the clipboard preview. */
@Composable
fun rememberCopy(): (String, Boolean) -> Unit {
    val clipboard = LocalClipboard.current
    val messenger = LocalMessenger.current
    val scope = rememberCoroutineScope()
    return remember(clipboard, messenger) {
        { text, sensitive ->
            val clip = ClipData.newPlainText("VaultScope", text)
            if (sensitive) {
                clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
            }
            scope.launch { clipboard.setClipEntry(ClipEntry(clip)) }
            messenger.show(tr(R.string.copied))
        }
    }
}

fun Context.shareText(text: String, title: String? = null) {
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, text)
        if (title != null) putExtra(Intent.EXTRA_SUBJECT, title)
    }
    startActivity(Intent.createChooser(intent, title))
}

@Composable
fun rememberShare(): (String, String?) -> Unit {
    val context = LocalContext.current
    return remember(context) { { text, title -> context.shareText(text, title) } }
}
