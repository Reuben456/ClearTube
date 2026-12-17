package com.cleartube.app.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.cleartube.app.data.model.FeedItem
import com.cleartube.app.data.model.Paged
import com.cleartube.app.data.model.VideoItem
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Generic infinite-scrolling list state, one per screen/back-stack entry. */
class PagedFeed<T>(private val loader: suspend (cursor: Any?) -> Paged<T>) : ViewModel() {
    var items by mutableStateOf<List<T>>(emptyList()); private set
    var loading by mutableStateOf(false); private set
    var refreshing by mutableStateOf(false); private set
    var error by mutableStateOf<String?>(null); private set
    var endReached by mutableStateOf(false); private set
    private var cursor: Any? = null
    private var job: Job? = null

    init { load(reset = true) }

    fun refresh() { refreshing = true; load(reset = true) }

    fun loadMore() { if (!loading && !endReached && error == null) load(reset = false) }

    fun retry() { error = null; load(reset = items.isEmpty()) }

    private fun load(reset: Boolean) {
        job?.cancel()
        loading = true
        job = viewModelScope.launch {
            runCatching { loader(if (reset) null else cursor) }
                .onSuccess { page ->
                    items = if (reset) page.items else items + page.items
                    cursor = page.next
                    endReached = page.next == null
                    error = null
                }
                .onFailure { if (it !is kotlinx.coroutines.CancellationException) error = it.message ?: it.javaClass.simpleName }
            loading = false
            refreshing = false
        }
    }
}

@Composable
fun LazyListState.OnNearEnd(threshold: Int = 5, action: () -> Unit) {
    val near by remember {
        derivedStateOf {
            val last = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            layoutInfo.totalItemsCount > 0 && last >= layoutInfo.totalItemsCount - threshold
        }
    }
    LaunchedEffect(this) { snapshotFlow { near }.collect { if (it) action() } }
}

/** Standard feed screen body: shimmer → list with pull-to-refresh + infinite scroll → error/empty. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FeedList(
    feed: PagedFeed<FeedItem>,
    actions: ItemActions,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    hideShorts: Boolean = false,
    emptyTitle: String = "Nothing here yet",
    contentPadding: PaddingValues = PaddingValues(bottom = 8.dp),
    state: LazyListState = rememberLazyListState(),
    header: (LazyListScope.() -> Unit)? = null,
) {
    val items = if (hideShorts) feed.items.filterNot { it is VideoItem && it.isShort } else feed.items
    state.OnNearEnd { feed.loadMore() }
    PullToRefreshBox(feed.refreshing, onRefresh = feed::refresh, modifier = modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = state, contentPadding = contentPadding) {
            header?.invoke(this)
            when {
                items.isEmpty() && feed.loading -> item { LoadingCards() }
                items.isEmpty() && feed.error != null -> item {
                    MessageState("Couldn't load", feed.error, action = "Try again", onAction = feed::retry)
                }
                items.isEmpty() && feed.endReached -> item { MessageState(emptyTitle) }
                else -> {
                    itemsIndexed(items, key = { i, it -> "$i:${it.url}" }) { _, it -> FeedItemView(it, actions, compact) }
                    if (!feed.endReached) item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            if (feed.error != null) MessageState("Couldn't load more", feed.error, action = "Retry", onAction = feed::retry)
                            else CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}
