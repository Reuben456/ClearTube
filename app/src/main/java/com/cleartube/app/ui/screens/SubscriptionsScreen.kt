package com.cleartube.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.cleartube.app.Graph
import com.cleartube.app.data.model.FeedItem
import com.cleartube.app.data.model.Paged
import com.cleartube.app.data.remote.YouTubeRepository
import com.cleartube.app.ui.components.FeedList
import com.cleartube.app.ui.components.ItemActions
import com.cleartube.app.ui.components.MessageState
import com.cleartube.app.ui.components.PagedFeed

@Composable
fun SubscriptionsScreen(actions: ItemActions, hideShorts: Boolean, hideWatched: Boolean, onSignIn: () -> Unit) {
    val subs by Graph.library.subscriptions.collectAsState()
    val account by Graph.auth.account.collectAsState()
    if (subs.isEmpty()) {
        MessageState(
            "No subscriptions yet",
            if (account == null) "Sign in with Google to bring your YouTube subscriptions, or tap Subscribe on any channel to follow it on this device."
            else "Channels you subscribe to will show up here.",
            icon = Icons.Rounded.Subscriptions,
            action = if (account == null) "Sign in with Google" else null,
            onAction = onSignIn,
        )
        return
    }
    val history by Graph.library.history.collectAsState()
    val watched = if (hideWatched) history.map { it.url }.toSet() else emptySet()
    key(subs.size) {
        val feed = viewModel(key = "subs-${subs.size}") {
            PagedFeed<FeedItem> {
                Paged(YouTubeRepository.subscriptionFeed(subs.map { it.url }).filterNot { it.url in watched }, null)
            }
        }
        FeedList(feed, actions, hideShorts = hideShorts, emptyTitle = "No recent uploads") {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    items(subs, key = { it.url }) { s ->
                        Column(
                            Modifier.width(68.dp).clickable { actions.openChannel(s.url) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AsyncImage(s.avatar, null, Modifier.size(56.dp).clip(CircleShape), contentScale = ContentScale.Crop)
                            Text(
                                s.name, style = MaterialTheme.typography.labelSmall, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}
