package com.cleartube.app.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.cleartube.app.data.model.ChannelItem
import com.cleartube.app.data.model.FeedItem
import com.cleartube.app.data.model.PlaylistItem
import com.cleartube.app.data.model.VideoItem

/** Actions available from any list of items; screens pass these down from the navigation host. */
data class ItemActions(
    val play: (VideoItem) -> Unit,
    val openChannel: (url: String) -> Unit,
    val openPlaylist: (url: String) -> Unit,
    val enqueue: (VideoItem) -> Unit,
    val toggleWatchLater: (VideoItem) -> Unit,
    val share: (url: String) -> Unit,
)

@Composable
fun FeedItemView(item: FeedItem, actions: ItemActions, compact: Boolean = false, progress: Float? = null) {
    when (item) {
        is VideoItem -> if (compact) VideoRow(item, actions, progress) else VideoCard(item, actions, progress)
        is ChannelItem -> ChannelRow(item) { actions.openChannel(item.url) }
        is PlaylistItem -> PlaylistRow(item) { actions.openPlaylist(item.url) }
    }
}

@Composable
fun Thumbnail(url: String?, durationSec: Long, live: Boolean, modifier: Modifier = Modifier, progress: Float? = null) {
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
        AsyncImage(url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        val badge = if (live) "LIVE" else formatDuration(durationSec)
        if (badge.isNotEmpty()) {
            Text(
                badge,
                color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .background(if (live) Color(0xFFCC0000) else Color.Black.copy(alpha = 0.78f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        if (progress != null && progress > 0.01f) {
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp),
                color = MaterialTheme.colorScheme.primary, trackColor = Color.White.copy(alpha = 0.35f),
                drawStopIndicator = {},
            )
        }
    }
}

@Composable
private fun VideoMenu(video: VideoItem, actions: ItemActions) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }, Modifier.size(32.dp)) {
            Icon(Icons.Rounded.MoreVert, "More", Modifier.size(18.dp))
        }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Play next in queue") }, { open = false; actions.enqueue(video) })
            DropdownMenuItem({ Text("Save to Watch later") }, { open = false; actions.toggleWatchLater(video) })
            video.uploaderUrl?.let { url -> DropdownMenuItem({ Text("Go to channel") }, { open = false; actions.openChannel(url) }) }
            DropdownMenuItem({ Text("Share") }, { open = false; actions.share(video.url) })
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoCard(video: VideoItem, actions: ItemActions, progress: Float? = null) {
    Column(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = { actions.play(video) }, onLongClick = { actions.enqueue(video) })
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Thumbnail(video.thumbnail, video.durationSec, video.isLive, Modifier.fillMaxWidth(), progress)
        Row(Modifier.padding(top = 10.dp)) {
            if (video.uploaderAvatar != null) {
                AsyncImage(
                    video.uploaderAvatar, null,
                    Modifier.padding(end = 10.dp).size(36.dp).clip(CircleShape)
                        .combinedClickable(onClick = { video.uploaderUrl?.let(actions.openChannel) }),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(video.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    joinDot(video.uploader, views(video.viewCount), video.uploadedText),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
            VideoMenu(video, actions)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoRow(video: VideoItem, actions: ItemActions, progress: Float? = null, trailing: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth()
            .combinedClickable(onClick = { actions.play(video) }, onLongClick = { actions.enqueue(video) })
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Thumbnail(video.thumbnail, video.durationSec, video.isLive, Modifier.width(164.dp), progress)
        Column(Modifier.weight(1f).padding(start = 10.dp)) {
            Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Text(video.uploader, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            val meta = joinDot(views(video.viewCount), video.uploadedText)
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        trailing?.invoke() ?: VideoMenu(video, actions)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ChannelRow(channel: ChannelItem, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(channel.thumbnail, null, Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentScale = ContentScale.Crop)
        Column(Modifier.padding(start = 16.dp).weight(1f)) {
            Text(channel.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val meta = joinDot(
                channel.subscriberCount.takeIf { it >= 0 }?.let { "${formatCount(it)} subscribers" },
                channel.videoCount.takeIf { it >= 0 }?.let { "$it videos" },
            )
            if (meta.isNotEmpty()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistRow(playlist: PlaylistItem, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Box(Modifier.width(164.dp)) {
            Thumbnail(playlist.thumbnail, 0, false, Modifier.fillMaxWidth())
            Row(
                Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.78f), RoundedCornerShape(4.dp)).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, null, tint = Color.White, modifier = Modifier.size(14.dp))
                if (playlist.count >= 0) Text(" ${playlist.count}", color = Color.White, fontSize = 11.sp)
            }
        }
        Column(Modifier.padding(start = 10.dp)) {
            Text(playlist.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            playlist.uploader?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            Text("Playlist", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Shimmer(modifier: Modifier) {
    val t = rememberInfiniteTransition(label = "shimmer")
    val a by t.animateFloat(0.35f, 0.7f, infiniteRepeatable(tween(800), RepeatMode.Reverse), label = "alpha")
    Box(modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = a * 0.15f), RoundedCornerShape(12.dp)))
}

@Composable
fun LoadingCards(count: Int = 4) {
    Column {
        repeat(count) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                Shimmer(Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                Shimmer(Modifier.padding(top = 10.dp).fillMaxWidth(0.85f).height(16.dp))
                Shimmer(Modifier.padding(top = 6.dp).fillMaxWidth(0.5f).height(12.dp))
            }
        }
    }
}

@Composable
fun MessageState(
    title: String,
    body: String? = null,
    icon: androidx.compose.ui.graphics.vector.ImageVector = Icons.Rounded.CloudOff,
    action: String? = null,
    onAction: () -> Unit = {},
) {
    Column(
        Modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Icon(icon, null, Modifier.padding(18.dp).size(36.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp), textAlign = TextAlign.Center)
        body?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        }
        if (action != null) Button(onAction, Modifier.padding(top = 16.dp)) { Text(action) }
    }
}
