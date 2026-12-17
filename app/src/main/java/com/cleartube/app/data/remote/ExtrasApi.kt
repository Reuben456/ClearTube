package com.cleartube.app.data.remote

import com.cleartube.app.data.SponsorCategory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request

val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }

@Serializable
data class SponsorSegment(
    val segment: List<Double>,
    val category: String,
    val actionType: String = "skip",
    val UUID: String = "",
) {
    val startMs get() = (segment[0] * 1000).toLong()
    val endMs get() = (segment[1] * 1000).toLong()
    val sponsorCategory get() = SponsorCategory.entries.firstOrNull { it.key == category }
}

@Serializable
data class Votes(val likes: Long = -1, val dislikes: Long = -1, val viewCount: Long = -1)

/** Crowd-sourced extras: SponsorBlock segments and Return YouTube Dislike counts. */
object ExtrasApi {

    suspend fun sponsorSegments(videoId: String): List<SponsorSegment> = withContext(Dispatchers.IO) {
        val categories = SponsorCategory.entries.joinToString(",", "[", "]") { "\"${it.key}\"" }
        val url = "https://sponsor.ajay.app/api/skipSegments".toHttpUrl().newBuilder()
            .addQueryParameter("videoID", videoId)
            .addQueryParameter("categories", categories)
            .build()
        runCatching {
            Http.client.newCall(Request.Builder().url(url).build()).execute().use { r ->
                if (!r.isSuccessful) return@use emptyList() // 404 = no segments
                json.decodeFromString<List<SponsorSegment>>(r.body!!.string())
                    .filter { it.segment.size == 2 && it.actionType == "skip" }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun votes(videoId: String): Votes? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder().url("https://returnyoutubedislikeapi.com/votes?videoId=$videoId").build()
            Http.client.newCall(req).execute().use { r ->
                if (r.isSuccessful) json.decodeFromString<Votes>(r.body!!.string()) else null
            }
        }.getOrNull()
    }
}
