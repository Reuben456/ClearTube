package com.cleartube.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NorthWest
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cleartube.app.Graph
import com.cleartube.app.data.model.FeedItem
import com.cleartube.app.data.model.videoIdFromUrl
import com.cleartube.app.data.model.watchUrl
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.data.remote.SearchFilter
import com.cleartube.app.data.remote.YouTubeRepository
import com.cleartube.app.ui.components.FeedList
import com.cleartube.app.ui.components.ItemActions
import com.cleartube.app.ui.components.PagedFeed
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun SearchScreen(actions: ItemActions, hideShorts: Boolean, onBack: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf<String?>(null) }
    var filter by rememberSaveable { mutableStateOf(SearchFilter.ALL) }
    var editing by rememberSaveable { mutableStateOf(true) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()

    fun submit(q: String) {
        val query = q.trim()
        if (query.isEmpty()) return
        // Pasted a video link? Just play it.
        videoIdFromUrl(query)?.let { id ->
            actions.play(VideoItem(watchUrl(id), "", null, "", null, null, 0, -1, null)); return
        }
        text = query; submitted = query; editing = false
        keyboard?.hide()
        scope.launch { Graph.library.addSearch(query) }
    }

    Column {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
            TextField(
                value = text,
                onValueChange = { text = it; editing = true },
                modifier = Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text("Search YouTube") },
                singleLine = true,
                shape = MaterialTheme.shapes.extraLarge,
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                trailingIcon = {
                    if (text.isNotEmpty()) IconButton({ text = ""; editing = true; focus.requestFocus() }) {
                        Icon(Icons.Rounded.Close, "Clear")
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(text) }),
            )
            IconButton({ submit(text) }) { Icon(Icons.Rounded.Search, "Search") }
        }
        LaunchedEffect(Unit) { if (submitted == null) focus.requestFocus() }

        if (editing || submitted == null) {
            Suggestions(text, onPick = ::submit, onFill = { text = it })
        } else {
            LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SearchFilter.entries) { f -> FilterChip(f == filter, { filter = f }, { Text(f.label) }) }
            }
            val q = submitted!!
            key(q, filter) {
                val feed = viewModel(key = "search-$q-$filter") {
                    PagedFeed<FeedItem> { c -> YouTubeRepository.search(q, filter, c) }
                }
                FeedList(feed, actions, compact = true, hideShorts = hideShorts, emptyTitle = "No results for \"$q\"")
            }
        }
    }
}

@Composable
private fun Suggestions(text: String, onPick: (String) -> Unit, onFill: (String) -> Unit) {
    val history by Graph.library.searches.collectAsState()
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(text) {
        delay(200) // debounce
        suggestions = runCatching { YouTubeRepository.suggestions(text) }.getOrDefault(emptyList())
    }
    val past = history.map { it.query }.filter { text.isBlank() || it.contains(text, ignoreCase = true) }.take(if (text.isBlank()) 15 else 3)
    LazyColumn {
        items(past, key = { "h:$it" }) { q ->
            ListItem(
                headlineContent = { Text(q) },
                leadingContent = { Icon(Icons.Rounded.History, null) },
                trailingContent = {
                    IconButton({ scope.launch { Graph.library.deleteSearch(q) } }) { Icon(Icons.Rounded.Close, "Remove") }
                },
                modifier = Modifier.clickable { onPick(q) },
            )
        }
        items(suggestions.filterNot { it in past }, key = { "s:$it" }) { q ->
            ListItem(
                headlineContent = { Text(q) },
                leadingContent = { Icon(Icons.Rounded.Search, null) },
                trailingContent = { IconButton({ onFill(q) }) { Icon(Icons.Rounded.NorthWest, "Fill") } },
                modifier = Modifier.clickable { onPick(q) },
            )
        }
    }
}
