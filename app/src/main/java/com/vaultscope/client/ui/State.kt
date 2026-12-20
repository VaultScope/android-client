package com.vaultscope.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import com.vaultscope.client.core.rethrowIfCancelled
import com.vaultscope.client.core.userMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// MARK: - Messages

/** Shows short messages in the app-wide snackbar. */
@Stable
class Messenger(private val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(message: String) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            host.showSnackbar(message)
        }
    }
}

val LocalMessenger = compositionLocalOf<Messenger> { error("No Messenger provided") }

// MARK: - Loadable data

/** Data fetched from the API, with its loading and error state. */
@Stable
class Loadable<T>(private val loader: suspend () -> T) {
    var value by mutableStateOf<T?>(null)
    var error by mutableStateOf<String?>(null)
        private set
    var isLoading by mutableStateOf(false)
        private set
    var hasLoaded by mutableStateOf(false)
        private set

    suspend fun load() {
        isLoading = true
        try {
            value = loader()
            error = null
        } catch (e: Exception) {
            e.rethrowIfCancelled()
            error = e.userMessage
        } finally {
            isLoading = false
            hasLoaded = true
        }
    }
}

/** Remembers a [Loadable] for [keys] and loads it once. */
@Composable
fun <T> rememberLoadable(vararg keys: Any?, loader: suspend () -> T): Loadable<T> {
    val loadable = remember(*keys) { Loadable(loader) }
    LaunchedEffect(loadable) { if (!loadable.hasLoaded) loadable.load() }
    return loadable
}

/**
 * Shows a spinner, an error with retry, or the content. The content can be pulled to refresh.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun <T> LoadableContent(
    loadable: Loadable<T>,
    modifier: Modifier = Modifier,
    onRefresh: (suspend () -> Unit)? = null,
    content: @Composable (T) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val value = loadable.value
    val refresh: suspend () -> Unit = onRefresh ?: { loadable.load() }
    when {
        value != null -> PullToRefreshBox(
            isRefreshing = loadable.isLoading,
            onRefresh = { scope.launch { refresh() } },
            modifier = modifier.fillMaxSize(),
        ) { content(value) }
        loadable.error != null -> ErrorState(loadable.error!!, onRetry = { scope.launch { loadable.load() } }, modifier)
        else -> Box(modifier.fillMaxSize()) { LoadingState() }
    }
}

// MARK: - Actions

/**
 * Runs user actions with one shared busy state: errors go to the snackbar, success gives haptic feedback
 * and an optional message.
 */
@Stable
class Actions(
    private val scope: CoroutineScope,
    private val messenger: Messenger,
    private val haptics: HapticFeedback,
) {
    /** The key of the action in progress, if any. */
    var busy by mutableStateOf<String?>(null)
        private set

    val isBusy: Boolean get() = busy != null

    fun run(key: String = "action", success: String? = null, onSuccess: suspend () -> Unit = {}, block: suspend () -> Unit) {
        if (busy != null) return
        scope.launch {
            busy = key
            try {
                block()
                haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                success?.let(messenger::show)
                onSuccess()
            } catch (e: Exception) {
                e.rethrowIfCancelled()
                messenger.show(e.userMessage)
            } finally {
                busy = null
            }
        }
    }
}

@Composable
fun rememberActions(): Actions {
    val scope = rememberCoroutineScope()
    val messenger = LocalMessenger.current
    val haptics = LocalHapticFeedback.current
    return remember(messenger, haptics) { Actions(scope, messenger, haptics) }
}
