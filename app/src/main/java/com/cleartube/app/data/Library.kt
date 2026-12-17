package com.cleartube.app.data

import com.cleartube.app.data.auth.GoogleAuth
import com.cleartube.app.data.local.HistoryEntry
import com.cleartube.app.data.local.LibraryDao
import com.cleartube.app.data.local.LocalSubscription
import com.cleartube.app.data.local.SavedVideo
import com.cleartube.app.data.model.ChannelItem
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.data.remote.YouTubeDataApi
import com.cleartube.app.data.remote.channelIdFromUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class Subscription(val url: String, val name: String, val avatar: String?)

/**
 * Single source of truth for "your stuff". When signed in, subscriptions come from (and are written
 * to) your Google account; when signed out they're kept locally — just like SmartTube's guest mode.
 */
class Library(
    private val dao: LibraryDao,
    private val auth: GoogleAuth,
    private val api: YouTubeDataApi,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val accountSubs = MutableStateFlow<List<Subscription>?>(null)

    val subscriptions: StateFlow<List<Subscription>> =
        combine(auth.account, accountSubs, dao.subscriptions()) { acc, remote, local ->
            if (acc != null && remote != null) remote
            else local.map { Subscription(it.url, it.name, it.avatar) }
        }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    val history = dao.history().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val watchLater = dao.watchLater().stateIn(scope, SharingStarted.Eagerly, emptyList())
    val searches = dao.searches().stateIn(scope, SharingStarted.Eagerly, emptyList())

    init {
        scope.launch { auth.account.collect { if (it != null) refreshAccountSubscriptions() else accountSubs.value = null } }
    }

    suspend fun refreshAccountSubscriptions() {
        runCatching { api.subscriptions() }.onSuccess { list ->
            accountSubs.value = list.map { Subscription(it.url, it.title, it.thumbnail) }
        }
    }

    fun isSubscribed(channelUrl: String) = subscriptions.value.any { sameChannel(it.url, channelUrl) }

    /** Toggles subscription; returns the new state. */
    suspend fun toggleSubscription(channelUrl: String, name: String, avatar: String?): Boolean {
        val subscribed = isSubscribed(channelUrl)
        val channelId = channelIdFromUrl(channelUrl)
        if (auth.account.value != null && channelId != null) {
            if (subscribed) api.subscriptionId(channelId)?.let { api.unsubscribe(it) } else api.subscribe(channelId)
            val current = accountSubs.value.orEmpty()
            accountSubs.value = if (subscribed) current.filterNot { sameChannel(it.url, channelUrl) }
            else current + Subscription(channelUrl, name, avatar)
        } else {
            if (subscribed) dao.unsubscribe(subscriptions.value.first { sameChannel(it.url, channelUrl) }.url)
            else dao.subscribe(LocalSubscription(channelUrl, name, avatar))
        }
        return !subscribed
    }

    /** Copies account subscriptions into local storage so they survive signing out. */
    suspend fun importAccountSubscriptionsLocally(): Int {
        val subs = api.subscriptions()
        subs.forEach { dao.subscribe(LocalSubscription(it.url, it.title, it.thumbnail)) }
        return subs.size
    }

    suspend fun addSubscriptionsLocally(channels: List<ChannelItem>) =
        channels.forEach { dao.subscribe(LocalSubscription(it.url, it.title, it.thumbnail)) }

    // History
    suspend fun recordWatch(video: VideoItem, positionMs: Long) = dao.upsertHistory(
        HistoryEntry(video.url, video.title, video.thumbnail, video.uploader, video.uploaderUrl, video.durationSec, positionMs, System.currentTimeMillis()),
    )
    suspend fun updatePosition(url: String, positionMs: Long) = dao.updatePosition(url, positionMs, System.currentTimeMillis())
    suspend fun historyEntry(url: String) = dao.historyEntry(url)
    suspend fun removeFromHistory(url: String) = dao.deleteHistory(url)
    suspend fun clearHistory() = dao.clearHistory()

    // Watch later (stored locally — YouTube no longer exposes Watch Later through its API)
    fun isSaved(url: String) = watchLater.value.any { it.url == url }
    suspend fun toggleWatchLater(v: VideoItem): Boolean {
        return if (isSaved(v.url)) { dao.unsave(v.url); false }
        else { dao.save(SavedVideo(v.url, v.title, v.thumbnail, v.uploader, v.uploaderUrl, v.durationSec)); true }
    }

    // Search history
    suspend fun addSearch(q: String) = dao.addSearch(com.cleartube.app.data.local.SearchQuery(q.trim()))
    suspend fun deleteSearch(q: String) = dao.deleteSearch(q)
    suspend fun clearSearches() = dao.clearSearches()

    private fun sameChannel(a: String, b: String): Boolean {
        val ia = channelIdFromUrl(a); val ib = channelIdFromUrl(b)
        return if (ia != null && ib != null) ia == ib else a.trimEnd('/') == b.trimEnd('/')
    }
}
