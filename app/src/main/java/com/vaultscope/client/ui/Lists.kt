package com.vaultscope.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch

/** A scrolling list with pull to refresh, inside a [PaneScaffold]'s padding. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefreshableList(
    padding: PaddingValues,
    onRefresh: suspend () -> Unit,
    modifier: Modifier = Modifier,
    state: LazyListState = rememberLazyListState(),
    content: LazyListScope.() -> Unit,
) {
    var refreshing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                try {
                    onRefresh()
                } finally {
                    refreshing = false
                }
            }
        },
        modifier = modifier.padding(padding).fillMaxSize(),
    ) {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = PaddingValues(bottom = 24.dp), content = content)
    }
}

/** A scrolling list for content that has nothing to refresh. */
@Composable
fun StaticList(padding: PaddingValues, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    LazyColumn(modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp), content = content)
}

/** Loads [loadable], then shows its value as a refreshable list. */
@Composable
fun <T> LoadableList(
    loadable: Loadable<T>,
    padding: PaddingValues,
    onRefresh: suspend () -> Unit = { loadable.load() },
    empty: (@Composable (T) -> Unit)? = null,
    isEmpty: (T) -> Boolean = { false },
    content: LazyListScope.(T) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val value = loadable.value
    when {
        value != null && empty != null && isEmpty(value) -> Box(Modifier.padding(padding).fillMaxSize()) { empty(value) }
        value != null -> RefreshableList(padding, onRefresh) { content(value) }
        loadable.error != null -> ErrorState(loadable.error!!, onRetry = { scope.launch { loadable.load() } }, Modifier.padding(padding))
        else -> LoadingState(Modifier.padding(padding))
    }
}

/** Tells lists that their data changed somewhere else, for example in the detail pane next to them. */
object Changes {
    val services = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val tickets = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val billing = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val ocd = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
}
