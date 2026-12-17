package com.cleartube.app.ui.screens

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbDownOffAlt
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material.icons.rounded.ThumbUpOffAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.cleartube.app.Graph
import com.cleartube.app.data.model.Comment
import com.cleartube.app.data.model.VideoDetails
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.data.remote.NotSignedInException
import com.cleartube.app.data.remote.Rating
import com.cleartube.app.data.remote.YouTubeRepository
import com.cleartube.app.player.NowPlaying
import com.cleartube.app.ui.components.FeedItemView
import com.cleartube.app.ui.components.ItemActions
import com.cleartube.app.ui.components.OnNearEnd
import com.cleartube.app.ui.components.PagedFeed
import com.cleartube.app.ui.components.formatCount
import com.cleartube.app.ui.components.joinDot
import com.cleartube.app.ui.components.prettyDate
import com.cleartube.app.ui.components.views
import kotlinx.coroutines.launch

/** Everything below the video on the expanded watch page. */
@Composable
fun WatchDetails(np: NowPlaying, actions: ItemActions, showMessage: (String) -> Unit, modifier: Modifier = Modifier) {
    val d = np.details
    var showComments by remember(np.video.url) { mutableStateOf(false) }
    var descExpanded by remember(np.video.url) { mutableStateOf(false) }
    val settings by Graph.settings.settings.collectAsState()
    val listState = rememberLazyListState()
    val queue by Graph.player.queue.collectAsState()
    LaunchedEffect(np.video.url) { listState.scrollToItem(0) }

    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
        item {
            Column(Modifier.fillMaxWidth().clickable { descExpanded = !descExpanded }.padding(horizontal = 16.dp, vertical = 12.dp).animateContentSize()) {
                Text(np.video.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleLarge, maxLines = if (descExpanded) 6 else 2, overflow = TextOverflow.Ellipsis)
                Text(
                    joinDot(views(d?.viewCount ?: np.video.viewCount), prettyDate(d?.uploadedText ?: np.video.uploadedText), if (descExpanded) null else "more"),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
                )
                if (descExpanded && d != null) {
                    Text(d.description.replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'"),
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
        item { ChannelBar(np, actions, showMessage) }
        item { ActionRow(np, actions, showMessage) }
        if (d != null && d.chapters.isNotEmpty()) item { Chapters(d) }
        if (d != null) item {
            Surface(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp).clip(RoundedCornerShape(12.dp)).clickable { showComments = true },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Text("Comments", Modifier.padding(14.dp), style = MaterialTheme.typography.titleSmall)
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Up next", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                Text("Autoplay", style = MaterialTheme.typography.labelMedium)
                Switch(settings.autoplay, Graph.settings::setAutoplay, Modifier.padding(start = 8.dp))
            }
        }
        if (queue.isNotEmpty()) item {
            Text("${queue.size} in your queue — ${queue.first().title}", Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when {
            d == null && np.error == null -> item { Box(Modifier.fillMaxWidth().padding(32.dp), Alignment.Center) { CircularProgressIndicator() } }
            d != null -> {
                val related = if (settings.hideShorts) d.related.filterNot { it is VideoItem && it.isShort } else d.related
                itemsIndexed(related, key = { i, it -> "$i:${it.url}" }) { _, item -> FeedItemView(item, actions, compact = true) }
            }
        }
    }

    if (showComments) CommentsSheet(np.video.url) { showComments = false }
}

@Composable
private fun ChannelBar(np: NowPlaying, actions: ItemActions, showMessage: (String) -> Unit) {
    val d = np.details
    val subs by Graph.library.subscriptions.collectAsState()
    val url = d?.uploaderUrl ?: np.video.uploaderUrl
    val subscribed = remember(subs, url) { url != null && Graph.library.isSubscribed(url) }
    Row(
        Modifier.fillMaxWidth().clickable(enabled = url != null) { url?.let(actions.openChannel) }.padding(horizontal = 16.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(d?.uploaderAvatar ?: np.video.uploaderAvatar, null, Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(d?.uploader ?: np.video.uploader, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if ((d?.subscriberCount ?: -1) >= 0) Text("${formatCount(d!!.subscriberCount)} subscribers", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (url != null) SubscribeButton(url, d?.uploader ?: np.video.uploader, d?.uploaderAvatar, subscribed, showMessage)
    }
}

@Composable
fun SubscribeButton(url: String, name: String, avatar: String?, subscribed: Boolean, showMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    val onClick: () -> Unit = {
        busy = true
        scope.launch {
            runCatching { Graph.library.toggleSubscription(url, name, avatar) }
                .onSuccess { showMessage(if (it) "Subscribed to $name" else "Unsubscribed") }
                .onFailure { showMessage(it.message ?: "Couldn't update subscription") }
            busy = false
        }
    }
    if (subscribed) FilledTonalButton(onClick, enabled = !busy) { Text("Subscribed") }
    else androidx.compose.material3.Button(onClick, enabled = !busy) { Text("Subscribe") }
}

@Composable
private fun ActionRow(np: NowPlaying, actions: ItemActions, showMessage: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    val account by Graph.auth.account.collectAsState()
    val saved = Graph.library.watchLater.collectAsState().value.any { it.url == np.video.url }
    var rating by remember(np.video.url) { mutableStateOf(Rating.NONE) }
    val id = np.details?.id
    LaunchedEffect(id, account) {
        if (id != null && account != null) rating = runCatching { Graph.dataApi.rating(id) }.getOrDefault(Rating.NONE)
    }
    fun rate(r: Rating) {
        if (id == null) return
        if (account == null) { showMessage("Sign in with Google to like or dislike videos"); return }
        val new = if (rating == r) Rating.NONE else r
        val old = rating
        rating = new
        scope.launch {
            runCatching { Graph.dataApi.rate(id, new) }.onFailure {
                rating = old
                showMessage(if (it is NotSignedInException) it.message!! else "Couldn't rate: ${it.message}")
            }
        }
    }
    val likes = np.details?.likeCount?.takeIf { it >= 0 } ?: np.votes?.likes
    val dislikes = np.votes?.dislikes

    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            AssistChip({ rate(Rating.LIKE) }, { Text(likes?.let(::formatCount)?.ifEmpty { "Like" } ?: "Like") },
                leadingIcon = { Icon(if (rating == Rating.LIKE) Icons.Rounded.ThumbUp else Icons.Rounded.ThumbUpOffAlt, null, Modifier.size(18.dp)) })
        }
        item {
            AssistChip({ rate(Rating.DISLIKE) }, { Text(dislikes?.takeIf { it >= 0 }?.let(::formatCount) ?: "Dislike") },
                leadingIcon = { Icon(if (rating == Rating.DISLIKE) Icons.Rounded.ThumbDown else Icons.Rounded.ThumbDownOffAlt, null, Modifier.size(18.dp)) })
        }
        item {
            AssistChip({ actions.toggleWatchLater(np.video) }, { Text(if (saved) "Saved" else "Watch later") },
                leadingIcon = { Icon(if (saved) Icons.Rounded.CheckCircle else Icons.Rounded.Schedule, null, Modifier.size(18.dp)) })
        }
        item {
            AssistChip({ actions.share(np.video.url) }, { Text("Share") },
                leadingIcon = { Icon(Icons.Rounded.Share, null, Modifier.size(18.dp)) })
        }
        if (account != null && id != null) item {
            var pick by remember { mutableStateOf(false) }
            AssistChip({ pick = true }, { Text("Save to playlist") },
                leadingIcon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null, Modifier.size(18.dp)) })
            if (pick) AddToPlaylistSheet(id, showMessage) { pick = false }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddToPlaylistSheet(videoId: String, showMessage: (String) -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var lists by remember { mutableStateOf<List<com.cleartube.app.data.model.PlaylistItem>?>(null) }
    LaunchedEffect(Unit) { lists = runCatching { Graph.dataApi.myPlaylists() }.getOrDefault(emptyList()) }
    ModalBottomSheet(onDismiss) {
        Text("Save to…", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp))
        val l = lists
        if (l == null) Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { CircularProgressIndicator() }
        else if (l.isEmpty()) Text("You have no playlists on YouTube", Modifier.padding(16.dp))
        else LazyColumn(Modifier.padding(bottom = 24.dp)) {
            items(l) { p ->
                androidx.compose.material3.ListItem(
                    headlineContent = { Text(p.title) },
                    modifier = Modifier.clickable {
                        scope.launch {
                            runCatching { Graph.dataApi.addToPlaylist(p.url.substringAfter("list="), videoId) }
                                .onSuccess { showMessage("Saved to ${p.title}") }
                                .onFailure { showMessage("Couldn't save: ${it.message}") }
                            onDismiss()
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun Chapters(d: VideoDetails) {
    Text("Chapters", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
    LazyRow(contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(d.chapters) { c ->
            Surface(
                Modifier.width(150.dp).clip(RoundedCornerShape(12.dp)).clickable { Graph.player.seekToChapter(c.startSec) },
                color = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                Column(Modifier.padding(10.dp)) {
                    Text(com.cleartube.app.ui.components.formatDuration(c.startSec.toLong()).ifEmpty { "0:00" },
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    Text(c.title, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CommentsSheet(videoUrl: String, onDismiss: () -> Unit) {
    val feed = remember(videoUrl) { PagedFeed<Comment> { c -> YouTubeRepository.comments(videoUrl, c) } }
    val state = rememberLazyListState()
    state.OnNearEnd { feed.loadMore() }
    ModalBottomSheet(onDismiss) {
        Text("Comments", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 16.dp))
        LazyColumn(Modifier.fillMaxWidth().height(560.dp), state = state) {
            items(feed.items) { CommentView(it) }
            item {
                Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                    when {
                        feed.loading -> CircularProgressIndicator()
                        feed.error != null -> Text("Couldn't load comments: ${feed.error}")
                        feed.items.isEmpty() -> Text("Comments are turned off or there are none yet")
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentView(c: Comment) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
        AsyncImage(c.avatar, null, Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh))
        Column(Modifier.padding(start = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (c.pinned) Icon(Icons.Rounded.PushPin, "Pinned", Modifier.size(12.dp).padding(end = 2.dp))
                Text(joinDot(c.author, c.published), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(c.text.replace(Regex("<br\\s*/?>"), "\n").replace(Regex("<[^>]*>"), "").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'"),
                style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ThumbUpOffAlt, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(" ${if (c.likes > 0) formatCount(c.likes.toLong()) else ""}", style = MaterialTheme.typography.labelSmall)
                if (c.replies > 0) Text("   ${c.replies} replies", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

/** Collapsed player docked above the bottom navigation. */
@Composable
fun MiniPlayer(np: NowPlaying, onExpand: () -> Unit, modifier: Modifier = Modifier) {
    val st = rememberPlayerUiState()
    val exo = Graph.player.exo
    Surface(modifier.fillMaxWidth().clickable(onClick = onExpand), color = MaterialTheme.colorScheme.surfaceContainer, tonalElevation = 3.dp) {
        Column {
            if (st.duration > 0) LinearProgressIndicator(
                progress = { (st.position.toFloat() / st.duration).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(2.dp), drawStopIndicator = {},
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                VideoSurface(Modifier.width(112.dp).aspectRatio(16f / 9f))
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(np.video.title.ifBlank { "Loading…" }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                    Text(np.video.uploader, style = MaterialTheme.typography.bodySmall, maxLines = 1, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton({ if (exo.isPlaying) exo.pause() else exo.play() }) {
                    Icon(if (st.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Play/pause")
                }
                IconButton({ Graph.player.stop() }) { Icon(Icons.Rounded.Close, "Close") }
            }
        }
    }
}
