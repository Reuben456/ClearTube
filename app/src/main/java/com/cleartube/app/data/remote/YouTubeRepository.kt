package com.cleartube.app.data.remote

import com.cleartube.app.data.model.ChannelDetails
import com.cleartube.app.data.model.ChannelItem
import com.cleartube.app.data.model.Chapter
import com.cleartube.app.data.model.Comment
import com.cleartube.app.data.model.FeedItem
import com.cleartube.app.data.model.Paged
import com.cleartube.app.data.model.PlaylistDetails
import com.cleartube.app.data.model.PlaylistItem
import com.cleartube.app.data.model.QualityOption
import com.cleartube.app.data.model.SubtitleTrack
import com.cleartube.app.data.model.VideoDetails
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.player.StreamSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.channel.ChannelInfo
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.tabs.ChannelTabInfo
import org.schabi.newpipe.extractor.comments.CommentsInfo
import org.schabi.newpipe.extractor.comments.CommentsInfoItem
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.concurrent.ConcurrentHashMap

enum class SearchFilter(val label: String, val newPipeFilter: String) {
    ALL("All", YoutubeSearchQueryHandlerFactory.ALL),
    VIDEOS("Videos", YoutubeSearchQueryHandlerFactory.VIDEOS),
    CHANNELS("Channels", YoutubeSearchQueryHandlerFactory.CHANNELS),
    PLAYLISTS("Playlists", YoutubeSearchQueryHandlerFactory.PLAYLISTS),
}

/**
 * All anonymous YouTube access goes through NewPipeExtractor. Because we play the raw media
 * streams it returns (not the YouTube web player), no ads are ever requested or shown.
 */
object YouTubeRepository {
    private val yt get() = ServiceList.YouTube

    /** StreamInfo is expensive to fetch; the player and the watch screen share it. */
    private val streamCache = ConcurrentHashMap<String, StreamInfo>()

    // ---------- Search ----------

    suspend fun suggestions(query: String): List<String> = io {
        if (query.isBlank()) emptyList() else yt.suggestionExtractor.suggestionList(query)
    }

    private class SearchCursor(val handler: org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler, val page: Page)

    suspend fun search(query: String, filter: SearchFilter, cursor: Any? = null): Paged<FeedItem> = io {
        if (cursor is SearchCursor) {
            val page = SearchInfo.getMoreItems(yt, cursor.handler, cursor.page)
            Paged(page.items.mapNotNull { it.toFeedItem() }, page.nextPage?.let { SearchCursor(cursor.handler, it) })
        } else {
            val handler = yt.searchQHFactory.fromQuery(query, listOf(filter.newPipeFilter), "")
            val info = SearchInfo.getInfo(yt, handler)
            Paged(info.relatedItems.mapNotNull { it.toFeedItem() }, info.nextPage?.let { SearchCursor(handler, it) })
        }
    }

    // ---------- Home / trending ----------

    /** YouTube "explore" feeds: trending_music, trending_gaming, trending_movies_and_shows, trending_podcasts_episodes, live. */
    suspend fun kiosk(id: String): List<FeedItem> = io {
        val extractor = yt.kioskList.getExtractorById(id, null)
        extractor.fetchPage()
        extractor.initialPage.items.mapNotNull { it.toFeedItem() }
    }

    /** "What's popular now": YouTube's category charts blended together. */
    suspend fun trending(): List<FeedItem> = coroutineScope {
        val lists = listOf("trending_music", "trending_gaming", "trending_movies_and_shows").map { id ->
            async { runCatching { kiosk(id).filterIsInstance<VideoItem>().filter { !it.isShort } }.getOrDefault(emptyList()) }
        }.awaitAll()
        val out = LinkedHashMap<String, FeedItem>()
        val max = lists.maxOfOrNull { it.size } ?: 0
        for (i in 0 until max) for (l in lists) l.getOrNull(i)?.let { out.putIfAbsent(it.url, it) }
        if (out.isEmpty()) error("Trending is unavailable right now") else out.values.toList()
    }

    // ---------- Video ----------

    suspend fun streamInfo(url: String, forceRefresh: Boolean = false): StreamInfo = io {
        if (!forceRefresh) streamCache[url]?.let { return@io it }
        StreamInfo.getInfo(yt, url).also { streamCache[url] = it }
    }

    suspend fun videoDetails(url: String): VideoDetails {
        val info = streamInfo(url)
        return VideoDetails(
            id = info.id,
            url = info.url,
            title = info.name,
            description = info.description?.content.orEmpty(),
            uploader = info.uploaderName.orEmpty(),
            uploaderUrl = info.uploaderUrl.orEmpty(),
            uploaderAvatar = info.uploaderAvatars.best(small = true),
            subscriberCount = info.uploaderSubscriberCount,
            viewCount = info.viewCount,
            likeCount = info.likeCount,
            uploadedText = info.textualUploadDate,
            thumbnail = info.thumbnails.best(),
            durationSec = info.duration,
            isLive = info.streamType.isLive(),
            chapters = info.streamSegments.map { Chapter(it.title, it.startTimeSeconds) },
            subtitles = info.subtitles.mapNotNull { s ->
                if (!s.isUrl) return@mapNotNull null
                // YouTube's timedtext endpoint serves any format; ExoPlayer handles WebVTT best.
                val url = if ("fmt=" in s.content) s.content.replace(Regex("fmt=[a-z0-9]+"), "fmt=vtt") else s.content + "&fmt=vtt"
                SubtitleTrack(
                    url = url,
                    language = s.languageTag,
                    label = s.displayLanguageName + if (s.isAutoGenerated) " (auto-generated)" else "",
                    autoGenerated = s.isAutoGenerated,
                    mimeType = "text/vtt",
                )
            }.distinctBy { it.label }.sortedBy { it.label },
            qualities = StreamSelector.qualityOptions(info),
            related = info.relatedItems.mapNotNull { it.toFeedItem() },
        )
    }

    // ---------- Comments ----------

    private class CommentsCursor(val info: CommentsInfo, val page: Page)

    suspend fun comments(videoUrl: String, cursor: Any? = null): Paged<Comment> = io {
        if (cursor is CommentsCursor) {
            val page = CommentsInfo.getMoreItems(yt, cursor.info, cursor.page)
            Paged(page.items.map { it.toComment() }, page.nextPage?.let { CommentsCursor(cursor.info, it) })
        } else {
            val info = CommentsInfo.getInfo(yt, videoUrl)
            if (info.isCommentsDisabled) return@io Paged(emptyList(), null)
            Paged(info.relatedItems.map { it.toComment() }, info.nextPage?.let { CommentsCursor(info, it) })
        }
    }

    // ---------- Channels ----------

    private val channelTabs = ConcurrentHashMap<String, List<ListLinkHandler>>()

    suspend fun channel(url: String): ChannelDetails = io {
        val info = ChannelInfo.getInfo(yt, url)
        val tabs = info.tabs.filter { it.contentFilters.isNotEmpty() }
        channelTabs[url] = tabs
        ChannelDetails(
            url = info.url,
            name = info.name,
            avatar = info.avatars.best(small = true),
            banner = info.banners.best(),
            subscriberCount = info.subscriberCount,
            description = info.description.orEmpty(),
            verified = info.isVerified,
            tabs = tabs.map { it.contentFilters.first() },
        )
    }

    private class TabCursor(val tab: ListLinkHandler, val page: Page)

    suspend fun channelTab(channelUrl: String, tabName: String, cursor: Any? = null): Paged<FeedItem> = io {
        if (cursor is TabCursor) {
            val page = ChannelTabInfo.getMoreItems(yt, cursor.tab, cursor.page)
            return@io Paged(page.items.mapNotNull { it.toFeedItem() }, page.nextPage?.let { TabCursor(cursor.tab, it) })
        }
        val tabs = channelTabs[channelUrl] ?: run { channel(channelUrl); channelTabs[channelUrl].orEmpty() }
        val tab = tabs.firstOrNull { it.contentFilters.first() == tabName } ?: return@io Paged(emptyList(), null)
        val info = ChannelTabInfo.getInfo(yt, tab)
        Paged(info.relatedItems.mapNotNull { it.toFeedItem() }, info.nextPage?.let { TabCursor(tab, it) })
    }

    /** Latest uploads of a channel via its lightweight RSS feed (used for the subscription feed). */
    suspend fun latestUploads(channelUrl: String): List<VideoItem> = io {
        val extractor = yt.getFeedExtractor(channelUrl)
        extractor.fetchPage()
        extractor.initialPage.items.mapNotNull { (it as? StreamInfoItem)?.toVideoItem() }
    }

    /** Merged, date-sorted feed of many channels' latest uploads. */
    suspend fun subscriptionFeed(channelUrls: List<String>, perChannel: Int = 6): List<VideoItem> = coroutineScope {
        val gate = Semaphore(8)
        channelUrls.distinct().map { url ->
            async {
                gate.withPermit { runCatching { latestUploads(url).take(perChannel) }.getOrDefault(emptyList()) }
            }
        }.awaitAll().flatten().sortedByDescending { it.uploadedEpochMs ?: 0L }
    }

    // ---------- Playlists ----------

    private class PlaylistCursor(val url: String, val page: Page)

    suspend fun playlist(url: String): Pair<PlaylistDetails, Paged<FeedItem>> = io {
        val info = PlaylistInfo.getInfo(yt, url)
        PlaylistDetails(
            url = info.url,
            name = info.name,
            uploader = info.uploaderName,
            count = info.streamCount,
            thumbnail = info.thumbnails.best(),
        ) to Paged(info.relatedItems.mapNotNull { it.toFeedItem() }, info.nextPage?.let { PlaylistCursor(url, it) })
    }

    suspend fun playlistMore(cursor: Any): Paged<FeedItem> = io {
        val c = cursor as PlaylistCursor
        val page = PlaylistInfo.getMoreItems(yt, c.url, c.page)
        Paged(page.items.mapNotNull { it.toFeedItem() }, page.nextPage?.let { PlaylistCursor(c.url, it) })
    }

    // ---------- Mapping ----------

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) { block() }

    fun InfoItem.toFeedItem(): FeedItem? = when (this) {
        is StreamInfoItem -> toVideoItem()
        is ChannelInfoItem -> ChannelItem(
            url = url, title = name, thumbnail = thumbnails.best(small = true),
            subscriberCount = subscriberCount, videoCount = streamCount, description = description,
        )
        is PlaylistInfoItem -> PlaylistItem(
            url = url, title = name, thumbnail = thumbnails.best(),
            uploader = uploaderName, count = streamCount,
        )
        else -> null
    }

    fun StreamInfoItem.toVideoItem() = VideoItem(
        url = url,
        title = name,
        thumbnail = thumbnails.best(),
        uploader = uploaderName.orEmpty(),
        uploaderUrl = uploaderUrl,
        uploaderAvatar = uploaderAvatars.best(small = true),
        durationSec = duration,
        viewCount = viewCount,
        uploadedText = textualUploadDate,
        uploadedEpochMs = runCatching { uploadDate?.instant?.toEpochMilli() }.getOrNull(),
        isLive = streamType.isLive(),
        isShort = isShortFormContent || url.contains("/shorts/"),
    )

    private fun CommentsInfoItem.toComment() = Comment(
        author = uploaderName.orEmpty(),
        avatar = uploaderAvatars.best(small = true),
        text = commentText?.content.orEmpty(),
        likes = likeCount,
        published = textualUploadDate,
        replies = replyCount,
        pinned = isPinned,
    )

    private fun StreamType.isLive() = this == StreamType.LIVE_STREAM || this == StreamType.AUDIO_LIVE_STREAM

    /** Picks a reasonably sized image: the smallest one that is still sharp enough. */
    fun List<Image>.best(small: Boolean = false): String? {
        if (isEmpty()) return null
        val target = if (small) 88 else 480
        val known = filter { it.height > 0 }.sortedBy { it.height }
        return (known.firstOrNull { it.height >= target } ?: known.lastOrNull() ?: last()).url
    }
}
