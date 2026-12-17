package com.cleartube.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.cleartube.app.Graph
import com.cleartube.app.data.model.FeedItem
import com.cleartube.app.data.model.Paged
import com.cleartube.app.data.model.PlaylistDetails
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.data.remote.YouTubeRepository
import com.cleartube.app.ui.components.FeedList
import com.cleartube.app.ui.components.ItemActions
import com.cleartube.app.ui.components.PagedFeed
import com.cleartube.app.ui.components.joinDot

private val detailsCache = mutableStateMapOf<String, PlaylistDetails>()

/** Public playlist (via NewPipe). */
@Composable
fun PlaylistScreen(url: String, actions: ItemActions) {
    val details = detailsCache[url]
    val feed = viewModel(key = "playlist-$url") {
        PagedFeed<FeedItem> { c ->
            if (c == null) YouTubeRepository.playlist(url).let { (d, page) -> detailsCache[url] = d; page }
            else YouTubeRepository.playlistMore(c)
        }
    }
    PlaylistBody(feed, details?.name ?: "Playlist", joinDot(details?.uploader, details?.count?.takeIf { it >= 0 }?.let { "$it videos" }), actions)
}

/** One of the signed-in user's own playlists (via the YouTube Data API); "LL" = liked videos. */
@Composable
fun MyPlaylistScreen(id: String, title: String, actions: ItemActions) {
    val feed = viewModel(key = "myplaylist-$id") {
        PagedFeed<FeedItem> { c ->
            val p = Graph.dataApi.playlistVideos(id, c as String?)
            Paged(p.items, p.next)
        }
    }
    PlaylistBody(feed, title, null, actions)
}

@Composable
private fun PlaylistBody(feed: PagedFeed<FeedItem>, title: String, subtitle: String?, actions: ItemActions) {
    val videos = feed.items.filterIsInstance<VideoItem>()
    fun playAll(list: List<VideoItem>) {
        list.firstOrNull()?.let { first -> actions.play(first); list.drop(1).take(200).forEach { Graph.player.enqueue(it, notify = false) } }
    }
    FeedList(feed, actions, compact = true, emptyTitle = "This playlist is empty") {
        item {
            Column(Modifier.padding(16.dp)) {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.fillMaxWidth().padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button({ playAll(videos) }, Modifier.weight(1f), enabled = videos.isNotEmpty()) {
                        Icon(Icons.Rounded.PlayArrow, null); Text(" Play all")
                    }
                    FilledTonalButton({ playAll(videos.shuffled()) }, Modifier.weight(1f), enabled = videos.isNotEmpty()) {
                        Icon(Icons.Rounded.Shuffle, null); Text(" Shuffle")
                    }
                    FilledTonalButton({ videos.forEach { Graph.player.enqueue(it, notify = false) } }, enabled = videos.isNotEmpty()) {
                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Add all to queue")
                    }
                }
            }
        }
    }
}
