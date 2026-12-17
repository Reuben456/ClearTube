package com.cleartube.app.data.remote

import com.cleartube.app.data.auth.GoogleAuth
import com.cleartube.app.data.model.ChannelItem
import com.cleartube.app.data.model.Paged
import com.cleartube.app.data.model.PlaylistItem
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.data.model.channelUrl
import com.cleartube.app.data.model.watchUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

class NotSignedInException : Exception("Sign in with Google to use this feature")

enum class Rating(val api: String) { LIKE("like"), DISLIKE("dislike"), NONE("none") }

/** Official YouTube Data API v3, authenticated with the signed-in user's OAuth token. */
class YouTubeDataApi(private val auth: GoogleAuth) {
    private val base = "https://www.googleapis.com/youtube/v3/"

    private suspend fun call(
        path: String,
        params: Map<String, String> = emptyMap(),
        method: String = "GET",
        body: RequestBody? = null,
        retry: Boolean = true,
    ): JsonObject? = withContext(Dispatchers.IO) {
        val token = auth.accessToken() ?: throw NotSignedInException()
        val url: HttpUrl = (base + path).toHttpUrl().newBuilder()
            .apply { params.forEach { (k, v) -> addQueryParameter(k, v) } }.build()
        val req = Request.Builder().url(url).header("Authorization", "Bearer $token")
            .method(method, body ?: if (method == "POST") ByteArray(0).toRequestBody() else null)
            .build()
        Http.client.newCall(req).execute().use { r ->
            if (r.code == 401 && retry) {
                auth.accessToken(forceRefresh = true) ?: throw NotSignedInException()
                return@withContext call(path, params, method, body, retry = false)
            }
            val text = r.body?.string().orEmpty()
            if (!r.isSuccessful) error("YouTube API ${r.code}: ${text.take(300)}")
            if (text.isBlank()) null else json.parseToJsonElement(text) as JsonObject
        }
    }

    suspend fun subscriptions(): List<ChannelItem> {
        val out = mutableListOf<ChannelItem>()
        var page: String? = null
        do {
            val res = call("subscriptions", buildMap {
                put("part", "snippet"); put("mine", "true"); put("maxResults", "50"); put("order", "alphabetical")
                page?.let { put("pageToken", it) }
            }) ?: break
            res.arr("items").forEach { item ->
                val s = item.obj("snippet")
                val id = s.obj("resourceId").str("channelId") ?: return@forEach
                out += ChannelItem(channelUrl(id), s.str("title").orEmpty(), s.thumb(), -1, -1, s.str("description"))
            }
            page = res.str("nextPageToken")
        } while (page != null && out.size < 2000)
        return out
    }

    suspend fun myPlaylists(): List<PlaylistItem> {
        val res = call("playlists", mapOf("part" to "snippet,contentDetails", "mine" to "true", "maxResults" to "50"))
        return res?.arr("items")?.map { p ->
            val s = p.obj("snippet")
            PlaylistItem(
                url = "https://www.youtube.com/playlist?list=${p.str("id")}",
                title = s.str("title").orEmpty(),
                thumbnail = s.thumb(),
                uploader = s.str("channelTitle"),
                count = p.obj("contentDetails").str("itemCount")?.toLongOrNull() ?: -1,
            )
        }.orEmpty()
    }

    /** Items of one of the user's playlists. Use "LL" for liked videos. */
    suspend fun playlistVideos(playlistId: String, pageToken: String? = null): Paged<VideoItem> {
        val res = call("playlistItems", buildMap {
            put("part", "snippet"); put("playlistId", playlistId); put("maxResults", "50")
            pageToken?.let { put("pageToken", it) }
        })
        val items = res?.arr("items")?.mapNotNull { item ->
            val s = item.obj("snippet")
            val vid = s.obj("resourceId").str("videoId") ?: return@mapNotNull null
            if (s.str("title") in setOf("Private video", "Deleted video")) return@mapNotNull null
            VideoItem(
                url = watchUrl(vid), title = s.str("title").orEmpty(), thumbnail = s.thumb(),
                uploader = s.str("videoOwnerChannelTitle").orEmpty(),
                uploaderUrl = s.str("videoOwnerChannelId")?.let(::channelUrl), uploaderAvatar = null,
                durationSec = -1, viewCount = -1, uploadedText = null,
            )
        }.orEmpty()
        return Paged(items, res?.str("nextPageToken"))
    }

    suspend fun rating(videoId: String): Rating {
        val res = call("videos/getRating", mapOf("id" to videoId))
        return when (res?.arr("items")?.firstOrNull()?.str("rating")) {
            "like" -> Rating.LIKE
            "dislike" -> Rating.DISLIKE
            else -> Rating.NONE
        }
    }

    suspend fun rate(videoId: String, rating: Rating) {
        call("videos/rate", mapOf("id" to videoId, "rating" to rating.api), method = "POST")
    }

    /** Returns the subscription resource id if subscribed to [channelId]. */
    suspend fun subscriptionId(channelId: String): String? {
        val res = call("subscriptions", mapOf("part" to "id", "mine" to "true", "forChannelId" to channelId))
        return res?.arr("items")?.firstOrNull()?.str("id")
    }

    suspend fun subscribe(channelId: String) {
        val body = """{"snippet":{"resourceId":{"kind":"youtube#channel","channelId":"$channelId"}}}"""
            .toRequestBody("application/json".toMediaType())
        call("subscriptions", mapOf("part" to "snippet"), method = "POST", body = body)
    }

    suspend fun unsubscribe(subscriptionId: String) {
        call("subscriptions", mapOf("id" to subscriptionId), method = "DELETE")
    }

    suspend fun addToPlaylist(playlistId: String, videoId: String) {
        val body = """{"snippet":{"playlistId":"$playlistId","resourceId":{"kind":"youtube#video","videoId":"$videoId"}}}"""
            .toRequestBody("application/json".toMediaType())
        call("playlistItems", mapOf("part" to "snippet"), method = "POST", body = body)
    }

    // --- tiny JSON helpers ---
    private fun JsonElement?.obj(key: String): JsonObject = (this as? JsonObject)?.get(key) as? JsonObject ?: JsonObject(emptyMap())
    private fun JsonElement?.arr(key: String): List<JsonElement> = ((this as? JsonObject)?.get(key) as? JsonArray).orEmpty()
    private fun JsonElement?.str(key: String): String? =
        runCatching { (this as? JsonObject)?.get(key)?.jsonPrimitive?.content }.getOrNull()
    private fun JsonObject.thumb(): String? {
        val t = obj("thumbnails")
        return listOf("high", "medium", "default").firstNotNullOfOrNull { t.obj(it).str("url") }
    }
}

private val CHANNEL_ID = Regex("""/channel/(UC[A-Za-z0-9_-]{22})""")
fun channelIdFromUrl(url: String?): String? = url?.let { CHANNEL_ID.find(it)?.groupValues?.get(1) }
