package com.cleartube.app.player

import android.media.MediaCodecList
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.dash.manifest.DashManifestParser
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleExtractor
import com.cleartube.app.data.Codec
import com.cleartube.app.data.model.QualityOption
import com.cleartube.app.data.model.SubtitleTrack
import com.cleartube.app.data.remote.Http
import com.cleartube.app.data.remote.USER_AGENT
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeOtfDashManifestCreator
import org.schabi.newpipe.extractor.services.youtube.dashmanifestcreators.YoutubeProgressiveDashManifestCreator
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Stream
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream

/** Chooses which of YouTube's separate video/audio streams to play, honoring user preferences. */
object StreamSelector {

    fun codecOf(codec: String?): Codec? = when {
        codec == null -> null
        codec.startsWith("avc") -> Codec.AVC
        codec.startsWith("vp9") || codec.startsWith("vp09") -> Codec.VP9
        codec.startsWith("av01") -> Codec.AV1
        else -> null
    }

    private val decoders: Set<String> by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filter { !it.isEncoder }.flatMap { it.supportedTypes.toList() }.map { it.lowercase() }.toSet()
    }

    private fun Codec.supported() = when (this) {
        Codec.AVC -> true
        Codec.VP9 -> MimeTypes.VIDEO_VP9 in decoders
        Codec.AV1 -> MimeTypes.VIDEO_AV1 in decoders
    }

    private fun videoCandidates(info: StreamInfo): List<VideoStream> =
        info.videoOnlyStreams.filter {
            it.isUrl && it.itagItem != null &&
                (it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP || it.deliveryMethod == DeliveryMethod.DASH) &&
                codecOf(it.codec)?.supported() == true
        }

    fun qualityOptions(info: StreamInfo): List<QualityOption> =
        videoCandidates(info)
            .map { QualityOption(label(it), it.height, it.fps, codecOf(it.codec)!!.name) }
            .distinctBy { it.label }
            .sortedWith(compareByDescending<QualityOption> { it.height }.thenByDescending { it.fps })

    private fun label(v: VideoStream) = "${v.height}p" + if (v.fps > 30) v.fps.toString() else ""

    /**
     * Highest quality ≤ [maxHeight]; within that height prefers [preferred] codec, then the most
     * efficient one the device can decode. [exactLabel] forces a specific quality (e.g. "720p60").
     */
    fun pickVideo(info: StreamInfo, maxHeight: Int, preferred: Codec, exactLabel: String? = null): VideoStream? {
        val all = videoCandidates(info)
        if (all.isEmpty()) return null
        val pool = exactLabel?.let { l -> all.filter { label(it) == l }.ifEmpty { null } }
            ?: all.filter { it.height <= maxHeight }.ifEmpty { listOf(all.minBy { it.height }) }
        val bestHeight = pool.maxOf { it.height }
        val bestFps = pool.filter { it.height == bestHeight }.maxOf { it.fps }
        val top = pool.filter { it.height == bestHeight && it.fps == bestFps }
        val order = listOf(preferred) + listOf(Codec.VP9, Codec.AVC, Codec.AV1).filter { it != preferred }
        return order.firstNotNullOfOrNull { c -> top.firstOrNull { codecOf(it.codec) == c } } ?: top.first()
    }

    fun pickAudio(info: StreamInfo): AudioStream? =
        info.audioStreams
            .filter { it.isUrl && it.itagItem != null && it.deliveryMethod != DeliveryMethod.HLS }
            .let { list ->
                list.filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }.ifEmpty { list }
            }
            .maxByOrNull { it.averageBitrate.coerceAtLeast(it.bitrate) }
}

@OptIn(UnstableApi::class)
object MediaSources {
    val dataSourceFactory: DataSource.Factory by lazy {
        OkHttpDataSource.Factory(Http.client).setUserAgent(USER_AGENT)
    }

    fun build(
        info: StreamInfo,
        video: VideoStream?,
        audio: AudioStream?,
        subtitle: SubtitleTrack?,
        mediaItem: MediaItem,
    ): MediaSource {
        val live = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        if (live && !info.hlsUrl.isNullOrEmpty()) {
            return HlsMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(info.hlsUrl).build())
        }

        val sources = mutableListOf<MediaSource>()
        if (video != null && audio != null) {
            sources += dash(video, info.duration, mediaItem)
            sources += dash(audio, info.duration, mediaItem)
        } else {
            // Fallback: a muxed (audio+video) progressive stream, usually ≤ 360p.
            val muxed = info.videoStreams.filter { it.isUrl }.maxByOrNull { it.height }
                ?: error("No playable stream found")
            sources += ProgressiveMediaSource.Factory(dataSourceFactory)
                .createMediaSource(mediaItem.buildUpon().setUri(muxed.content).build())
        }
        if (subtitle != null) sources += captions(subtitle)
        return if (sources.size == 1) sources[0] else MergingMediaSource(true, *sources.toTypedArray())
    }

    /**
     * Captions are parsed into cues while downloading (Media3 no longer decodes raw WebVTT in the
     * text renderer — attaching it as a plain sample stream crashes playback).
     */
    private fun captions(track: SubtitleTrack): MediaSource {
        val format = Format.Builder()
            .setSampleMimeType(MimeTypes.TEXT_VTT)
            .setLanguage(track.language)
            .setLabel(track.label)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val parserFactory = DefaultSubtitleParserFactory()
        val extractors = ExtractorsFactory { arrayOf(SubtitleExtractor(parserFactory.create(format), format)) }
        return ProgressiveMediaSource.Factory(dataSourceFactory, extractors)
            .createMediaSource(MediaItem.fromUri(track.url))
    }

    /** Wraps a single YouTube itag stream in a generated DASH manifest so ExoPlayer can seek in it efficiently. */
    private fun dash(stream: Stream, durationSec: Long, mediaItem: MediaItem): MediaSource {
        val itag = stream.itagItem!!
        val manifest = if (stream.deliveryMethod == DeliveryMethod.DASH) {
            YoutubeOtfDashManifestCreator.fromOtfStreamingUrl(stream.content, itag, durationSec)
        } else {
            YoutubeProgressiveDashManifestCreator.fromProgressiveStreamingUrl(stream.content, itag, durationSec)
        }
        val parsed = DashManifestParser().parse(Uri.parse(stream.content), manifest.byteInputStream())
        return DashMediaSource.Factory(dataSourceFactory).createMediaSource(parsed, mediaItem)
    }
}
