package com.cleartube.app.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import com.cleartube.app.data.Library
import com.cleartube.app.data.SegmentMode
import com.cleartube.app.data.SettingsRepository
import com.cleartube.app.data.model.SubtitleTrack
import com.cleartube.app.data.model.VideoDetails
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.data.remote.ExtrasApi
import com.cleartube.app.data.remote.SponsorSegment
import com.cleartube.app.data.remote.Votes
import com.cleartube.app.data.remote.YouTubeRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo

data class NowPlaying(
    val video: VideoItem,
    val details: VideoDetails? = null,
    val loading: Boolean = true,
    val error: String? = null,
    val quality: String? = null,
    val subtitle: SubtitleTrack? = null,
    val segments: List<SponsorSegment> = emptyList(),
    val votes: Votes? = null,
)

/**
 * Owns the single app-wide ExoPlayer. The UI, the mini player, the notification and PiP all
 * observe the same instance, so playback continues seamlessly across screens and in background.
 */
@OptIn(UnstableApi::class)
class PlayerController(
    context: Context,
    private val settings: SettingsRepository,
    private val library: Library,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val exo: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            true,
        )
        .setHandleAudioBecomingNoisy(true)
        .setWakeMode(C.WAKE_MODE_NETWORK)
        .setSeekBackIncrementMs(10_000)
        .setSeekForwardIncrementMs(10_000)
        .build()

    /** What the media session / notification sees: adds a working "next" button. */
    val sessionPlayer: Player = object : ForwardingPlayer(exo) {
        override fun getAvailableCommands(): Player.Commands = super.getAvailableCommands().buildUpon()
            .add(Player.COMMAND_SEEK_TO_NEXT).add(Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM).build()
        override fun isCommandAvailable(command: Int) =
            command == Player.COMMAND_SEEK_TO_NEXT || command == Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM ||
                super.isCommandAvailable(command)
        override fun seekToNext() = playNext()
        override fun seekToNextMediaItem() = playNext()
    }

    private val _nowPlaying = MutableStateFlow<NowPlaying?>(null)
    val nowPlaying: StateFlow<NowPlaying?> = _nowPlaying.asStateFlow()

    /** Segment the user may skip manually (categories set to "Show skip button"). */
    private val _skipPrompt = MutableStateFlow<SponsorSegment?>(null)
    val skipPrompt: StateFlow<SponsorSegment?> = _skipPrompt.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private val _queue = MutableStateFlow<List<VideoItem>>(emptyList())
    val queue: StateFlow<List<VideoItem>> = _queue.asStateFlow()

    private val _loop = MutableStateFlow(false)
    val loop: StateFlow<Boolean> = _loop.asStateFlow()

    private val _sleepAt = MutableStateFlow<Long?>(null)
    val sleepAt: StateFlow<Long?> = _sleepAt.asStateFlow()

    private var info: StreamInfo? = null
    private var loadJob: Job? = null
    private var sleepJob: Job? = null
    private val autoSkipped = mutableSetOf<String>()
    private var retried = false

    init {
        exo.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_ENDED) onEnded()
            }
            override fun onPlayerError(error: PlaybackException) {
                val np = _nowPlaying.value ?: return
                if (!retried) { // Stream URLs expire; refresh once and resume where we were.
                    retried = true
                    val pos = exo.currentPosition
                    load(np.video, startMs = pos, forceRefresh = true)
                } else {
                    _nowPlaying.update { it?.copy(loading = false, error = error.localizedMessage ?: "Playback error") }
                }
            }
        })
        scope.launch { monitorLoop() }
    }

    fun play(video: VideoItem) {
        if (_nowPlaying.value?.video?.url == video.url && _nowPlaying.value?.error == null) {
            exo.play(); return
        }
        saveProgress()
        retried = false
        load(video, startMs = null, forceRefresh = false)
    }

    private fun load(video: VideoItem, startMs: Long?, forceRefresh: Boolean) {
        loadJob?.cancel()
        autoSkipped.clear()
        _skipPrompt.value = null
        if (!forceRefresh) {
            exo.stop()
            _nowPlaying.value = NowPlaying(video)
        } else {
            _nowPlaying.update { it?.copy(loading = true, error = null) }
        }
        loadJob = scope.launch {
            try {
                val s = settings.settings.value
                val streamInfo = YouTubeRepository.streamInfo(video.url, forceRefresh)
                info = streamInfo
                val details = YouTubeRepository.videoDetails(video.url)
                val full = video.copy(
                    title = details.title, thumbnail = details.thumbnail ?: video.thumbnail,
                    uploader = details.uploader, uploaderUrl = details.uploaderUrl,
                    uploaderAvatar = details.uploaderAvatar, durationSec = details.durationSec,
                    viewCount = details.viewCount, isLive = details.isLive,
                )
                // Always attach the best caption track; the CC toggle just shows/hides it instantly.
                val subtitle = pickSubtitle(details.subtitles, captionLanguage())
                val keepQuality = if (forceRefresh) _nowPlaying.value?.quality else null
                val start = startMs ?: if (s.resumePlayback && !details.isLive) {
                    library.historyEntry(video.url)?.positionMs?.takeIf { pos ->
                        details.durationSec <= 0 || pos < details.durationSec * 1000 - 15_000
                    } ?: 0L
                } else 0L

                val quality = prepare(streamInfo, full, keepQuality, subtitle, start)
                applyCaptionVisibility(s.captionsOn)
                exo.playbackParameters = exo.playbackParameters.withSpeed(s.speed)
                exo.playWhenReady = true
                _nowPlaying.value = NowPlaying(full, details, loading = false, quality = quality, subtitle = subtitle)

                if (s.saveHistory) library.recordWatch(full, start)
                if (s.sponsorBlock) launch {
                    val segs = ExtrasApi.sponsorSegments(details.id)
                    _nowPlaying.update { if (it?.video?.url == video.url) it.copy(segments = segs) else it }
                }
                if (s.returnDislikes) launch {
                    val votes = ExtrasApi.votes(details.id)
                    _nowPlaying.update { if (it?.video?.url == video.url) it.copy(votes = votes) else it }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                _nowPlaying.update { it?.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    /** Builds and sets the media source; returns the chosen quality label. */
    private fun prepare(
        streamInfo: StreamInfo, video: VideoItem, qualityLabel: String?, subtitle: SubtitleTrack?, startMs: Long,
    ): String? {
        val s = settings.settings.value
        val v = StreamSelector.pickVideo(streamInfo, s.maxQuality, s.codec, qualityLabel)
        val a = StreamSelector.pickAudio(streamInfo)
        val item = MediaItem.Builder()
            .setMediaId(video.url)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(video.title)
                    .setArtist(video.uploader)
                    .setArtworkUri(video.thumbnail?.let(Uri::parse))
                    .build(),
            )
            .build()
        exo.setMediaSource(MediaSources.build(streamInfo, v, a, subtitle, item), startMs)
        exo.prepare()
        return v?.let { "${it.height}p" + if (it.fps > 30) it.fps.toString() else "" }
    }

    private fun rebuild(quality: String?, subtitle: SubtitleTrack?) {
        val np = _nowPlaying.value ?: return
        val streamInfo = info ?: return
        val pos = exo.currentPosition
        val wasPlaying = exo.playWhenReady
        val q = runCatching { prepare(streamInfo, np.video, quality, subtitle, pos) }.getOrElse {
            _messages.tryEmit("Couldn't switch: ${it.message}"); return
        }
        exo.playWhenReady = wasPlaying
        _nowPlaying.update { it?.copy(quality = q, subtitle = subtitle) }
    }

    fun setQuality(label: String) = rebuild(label, _nowPlaying.value?.subtitle)

    /** Picks a specific caption track (from the language list) and turns captions on. */
    fun setSubtitle(track: SubtitleTrack) {
        if (track != _nowPlaying.value?.subtitle) rebuild(_nowPlaying.value?.quality, track)
        settings.setSubtitleLanguage(track.language.substringBefore('-'))
        setCaptionsOn(true)
    }

    /** All caption choices for the current video, plus machine translation into your language. */
    fun captionChoices(): List<SubtitleTrack> {
        val subs = _nowPlaying.value?.details?.subtitles.orEmpty()
        val lang = captionLanguage()
        val translated = translationOf(subs, lang)
        return if (translated != null && subs.none { it.language.startsWith(lang) }) listOf(translated) + subs else subs
    }

    /** One-tap CC toggle. Instant: the track is already loaded, we just enable/disable text rendering. */
    fun toggleCaptions() {
        val on = !settings.settings.value.captionsOn
        if (on && _nowPlaying.value?.subtitle == null) {
            val np = _nowPlaying.value
            val track = np?.details?.let { pickSubtitle(it.subtitles, captionLanguage()) }
            if (np?.details != null && track == null) { _messages.tryEmit("No captions for this video"); return }
            if (track != null) rebuild(np.quality, track)
        }
        setCaptionsOn(on)
        _messages.tryEmit(if (on) "Captions on" else "Captions off")
    }

    private fun setCaptionsOn(on: Boolean) {
        settings.setCaptionsOn(on)
        applyCaptionVisibility(on)
    }

    private fun applyCaptionVisibility(on: Boolean) {
        exo.trackSelectionParameters = exo.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !on)
            .build()
    }

    private fun captionLanguage(): String =
        settings.settings.value.subtitleLanguage.ifBlank { java.util.Locale.getDefault().language.ifBlank { "en" } }

    /** Human captions in [lang] → auto-generated in [lang] → YouTube auto-translation → nothing. */
    private fun pickSubtitle(subs: List<SubtitleTrack>, lang: String): SubtitleTrack? =
        subs.firstOrNull { it.language.startsWith(lang) && !it.autoGenerated }
            ?: subs.firstOrNull { it.language.startsWith(lang) }
            ?: translationOf(subs, lang)

    private fun translationOf(subs: List<SubtitleTrack>, lang: String): SubtitleTrack? {
        val source = subs.firstOrNull { !it.autoGenerated } ?: subs.firstOrNull() ?: return null
        val name = java.util.Locale(lang).getDisplayLanguage(java.util.Locale.getDefault()).ifBlank { lang }
        return source.copy(
            url = source.url.replace(Regex("&tlang=[^&]*"), "") + "&tlang=$lang",
            language = lang, label = "$name (auto-translated)", autoGenerated = true, translated = true,
        )
    }

    fun setSpeed(speed: Float) {
        exo.playbackParameters = exo.playbackParameters.withSpeed(speed)
        settings.setSpeed(speed)
    }

    fun toggleLoop() { _loop.value = !_loop.value }

    fun enqueue(video: VideoItem, notify: Boolean = true) {
        if (_nowPlaying.value == null) { play(video); return }
        _queue.update { it + video }
        if (notify) _messages.tryEmit("Added to queue")
    }
    fun removeFromQueue(video: VideoItem) = _queue.update { q -> q.filterNot { it.url == video.url } }

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null) { _sleepAt.value = null; return }
        val at = System.currentTimeMillis() + minutes * 60_000L
        _sleepAt.value = at
        sleepJob = scope.launch {
            delay(minutes * 60_000L)
            exo.pause()
            _sleepAt.value = null
            _messages.tryEmit("Sleep timer: playback paused")
        }
    }

    fun skipCurrentSegment() {
        val seg = _skipPrompt.value ?: return
        exo.seekTo(seg.endMs)
        _skipPrompt.value = null
    }

    fun seekToChapter(startSec: Int) = exo.seekTo(startSec * 1000L)

    fun playNext() {
        val next = _queue.value.firstOrNull()?.also { removeFromQueue(it) }
            ?: _nowPlaying.value?.details?.related?.filterIsInstance<VideoItem>()
                ?.firstOrNull { !it.isLive && !it.isShort }
            ?: return
        play(next)
    }

    fun stop() {
        saveProgress()
        loadJob?.cancel()
        exo.stop()
        exo.clearMediaItems()
        _nowPlaying.value = null
        _skipPrompt.value = null
    }

    private fun onEnded() {
        val np = _nowPlaying.value ?: return
        scope.launch { library.updatePosition(np.video.url, 0) }
        when {
            _loop.value -> { exo.seekTo(0); exo.play() }
            _queue.value.isNotEmpty() || settings.settings.value.autoplay -> playNext()
        }
    }

    private fun saveProgress() {
        val np = _nowPlaying.value ?: return
        if (np.loading || !settings.settings.value.saveHistory) return
        val pos = exo.currentPosition
        scope.launch { library.updatePosition(np.video.url, pos) }
    }

    /** Drives SponsorBlock auto-skip / skip prompts and periodically persists watch progress. */
    private suspend fun monitorLoop() {
        var ticks = 0
        while (scope.isActive) {
            delay(250)
            val np = _nowPlaying.value ?: continue
            if (!exo.isPlaying) continue
            val pos = exo.currentPosition
            val s = settings.settings.value

            if (s.sponsorBlock && np.segments.isNotEmpty()) {
                val seg = np.segments.firstOrNull { pos >= it.startMs && pos < it.endMs - 500 }
                val mode = seg?.sponsorCategory?.let { s.segmentModes[it] } ?: SegmentMode.OFF
                when {
                    seg != null && mode == SegmentMode.SKIP && seg.UUID !in autoSkipped -> {
                        autoSkipped += seg.UUID
                        exo.seekTo(seg.endMs)
                        _skipPrompt.value = null
                        _messages.tryEmit("Skipped ${seg.sponsorCategory?.label?.lowercase() ?: "segment"}")
                    }
                    seg != null && mode == SegmentMode.ASK -> _skipPrompt.value = seg
                    else -> if (_skipPrompt.value != null) _skipPrompt.value = null
                }
            }
            if (++ticks % 20 == 0) saveProgress() // every ~5s
        }
    }
}
