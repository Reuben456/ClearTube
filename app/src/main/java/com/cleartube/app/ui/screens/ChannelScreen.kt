package com.cleartube.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.cleartube.app.data.model.ChannelDetails
import com.cleartube.app.data.model.FeedItem
import com.cleartube.app.data.remote.YouTubeRepository
import com.cleartube.app.ui.components.FeedList
import com.cleartube.app.ui.components.ItemActions
import com.cleartube.app.ui.components.MessageState
import com.cleartube.app.ui.components.PagedFeed
import com.cleartube.app.ui.components.formatCount
import kotlinx.coroutines.launch

class ChannelVm(val url: String) : ViewModel() {
    var details by mutableStateOf<ChannelDetails?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    init { load() }
    fun load() {
        error = null
        viewModelScope.launch {
            runCatching { YouTubeRepository.channel(url) }.onSuccess { details = it }.onFailure { error = it.message }
        }
    }
}

private fun tabLabel(t: String) = when (t) {
    "videos" -> "Videos"; "shorts" -> "Shorts"; "streams", "livestreams" -> "Live"
    "playlists" -> "Playlists"; "albums" -> "Albums"; "channels" -> "Channels"
    else -> t.replaceFirstChar { it.uppercase() }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun ChannelScreen(url: String, actions: ItemActions, subscribeButton: @Composable (ChannelDetails) -> Unit) {
    val vm = viewModel(key = "channel-$url") { ChannelVm(url) }
    val d = vm.details
    when {
        vm.error != null && d == null -> { MessageState("Couldn't load channel", vm.error, action = "Retry", onAction = vm::load); return }
        d == null -> { Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }; return }
    }
    val tabs = d!!.tabs.filter { it != "about" }
    var selected by rememberSaveable { mutableIntStateOf(0) }

    Column {
        key(selected) {
            val tab = tabs.getOrNull(selected) ?: "videos"
            val feed = viewModel(key = "channel-$url-$tab") { PagedFeed<FeedItem> { c -> YouTubeRepository.channelTab(url, tab, c) } }
            FeedList(feed, actions, compact = tab != "shorts", emptyTitle = "No ${tabLabel(tab).lowercase()}") {
                item {
                    Column {
                        if (d.banner != null) {
                            AsyncImage(d.banner, null, Modifier.fillMaxWidth().aspectRatio(5.5f), contentScale = ContentScale.Crop)
                        }
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(d.avatar, null, Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh), contentScale = ContentScale.Crop)
                            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(d.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (d.verified) Icon(Icons.Rounded.Verified, "Verified", Modifier.padding(start = 4.dp).size(18.dp))
                                }
                                if (d.subscriberCount >= 0) Text("${formatCount(d.subscriberCount)} subscribers", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (d.description.isNotBlank()) {
                            Text(d.description, Modifier.padding(horizontal = 16.dp), maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Box(Modifier.padding(16.dp).fillMaxWidth()) { subscribeButton(d) }
                        if (tabs.size > 1) PrimaryScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp) {
                            tabs.forEachIndexed { i, t -> Tab(i == selected, { selected = i }, text = { Text(tabLabel(t)) }) }
                        }
                    }
                }
            }
        }
    }
}
