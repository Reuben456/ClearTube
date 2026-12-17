package com.cleartube.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.cleartube.app.Graph
import com.cleartube.app.data.model.PlaylistItem
import com.cleartube.app.ui.components.ItemActions
import com.cleartube.app.ui.components.MessageState
import com.cleartube.app.ui.components.PlaylistRow
import com.cleartube.app.ui.components.Thumbnail
import com.cleartube.app.ui.components.VideoRow
import kotlinx.coroutines.launch

@Composable
fun LibraryScreen(
    actions: ItemActions,
    openHistory: () -> Unit,
    openWatchLater: () -> Unit,
    openMyPlaylist: (id: String, title: String) -> Unit,
    openQueue: () -> Unit,
) {
    val history by Graph.library.history.collectAsState()
    val later by Graph.library.watchLater.collectAsState()
    val queue by Graph.player.queue.collectAsState()
    val account by Graph.auth.account.collectAsState()
    var playlists by remember { mutableStateOf<List<PlaylistItem>>(emptyList()) }
    LaunchedEffect(account) {
        playlists = if (account == null) emptyList() else runCatching { Graph.dataApi.myPlaylists() }.getOrDefault(emptyList())
    }

    LazyColumn(contentPadding = PaddingValues(bottom = 16.dp)) {
        item { SectionHeader("History", Icons.Rounded.History, openHistory) }
        item {
            if (history.isEmpty()) {
                Text("Videos you watch will appear here", Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(history.take(20), key = { it.url }) { h ->
                    Column(Modifier.width(150.dp).clickable { actions.play(h.toVideo()) }) {
                        Thumbnail(h.thumbnail, h.durationSec, false, Modifier.fillMaxWidth(), h.progress)
                        Text(h.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
                        Text(h.uploader, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
        item {
            LibraryRow(Icons.Rounded.Schedule, "Watch later", "${later.size} videos", openWatchLater)
            LibraryRow(Icons.AutoMirrored.Rounded.QueueMusic, "Queue", if (queue.isEmpty()) "Empty" else "${queue.size} up next", openQueue)
            if (account != null) LibraryRow(Icons.Rounded.ThumbUp, "Liked videos", "From your YouTube account") { openMyPlaylist("LL", "Liked videos") }
        }
        if (playlists.isNotEmpty()) {
            item { SectionHeader("Your playlists", Icons.AutoMirrored.Rounded.PlaylistPlay, null) }
            items(playlists, key = { it.url }) { p ->
                PlaylistRow(p) { openMyPlaylist(p.url.substringAfter("list="), p.title) }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onMore: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 12.dp).weight(1f))
        if (onMore != null) TextButton(onMore) { Text("See all") }
    }
}

@Composable
private fun LibraryRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(sub) },
        leadingContent = { Icon(icon, null) },
        trailingContent = { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
fun HistoryScreen(actions: ItemActions) {
    val history by Graph.library.history.collectAsState()
    val scope = rememberCoroutineScope()
    if (history.isEmpty()) { MessageState("No watch history", icon = Icons.Rounded.History); return }
    LazyColumn {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton({ scope.launch { Graph.library.clearHistory() } }) {
                    Icon(Icons.Rounded.DeleteSweep, null); Text(" Clear all")
                }
            }
        }
        items(history, key = { it.url }) { h ->
            VideoRow(h.toVideo(), actions, h.progress) {
                IconButton({ scope.launch { Graph.library.removeFromHistory(h.url) } }) { Icon(Icons.Rounded.Close, "Remove") }
            }
        }
    }
}

@Composable
fun WatchLaterScreen(actions: ItemActions) {
    val later by Graph.library.watchLater.collectAsState()
    if (later.isEmpty()) { MessageState("Nothing saved", "Use ⋮ → Save to Watch later on any video.", icon = Icons.Rounded.Schedule); return }
    LazyColumn {
        items(later, key = { it.url }) { v ->
            VideoRow(v.toVideo(), actions) {
                IconButton({ actions.toggleWatchLater(v.toVideo()) }) { Icon(Icons.Rounded.Close, "Remove") }
            }
        }
    }
}

@Composable
fun QueueScreen(actions: ItemActions) {
    val queue by Graph.player.queue.collectAsState()
    if (queue.isEmpty()) {
        MessageState("Queue is empty", "Long-press any video, or use ⋮ → Play next, to line it up.", icon = Icons.AutoMirrored.Rounded.QueueMusic)
        return
    }
    LazyColumn {
        items(queue, key = { it.url }) { v ->
            VideoRow(v, actions) { IconButton({ Graph.player.removeFromQueue(v) }) { Icon(Icons.Rounded.Close, "Remove") } }
        }
    }
}
