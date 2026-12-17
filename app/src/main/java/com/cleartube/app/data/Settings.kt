package com.cleartube.app.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class ThemeMode(val label: String) { SYSTEM("System default"), LIGHT("Light"), DARK("Dark"), AMOLED("Pure black") }

enum class Codec(val label: String) { AVC("H.264 (most compatible)"), VP9("VP9 (better quality)"), AV1("AV1 (newest devices)") }

enum class CaptionSize(val label: String, val scale: Float) { SMALL("Small", 0.8f), NORMAL("Normal", 1f), LARGE("Large", 1.3f), HUGE("Extra large", 1.7f) }

enum class SegmentMode(val label: String) { SKIP("Auto skip"), ASK("Show skip button"), OFF("Ignore") }

enum class SponsorCategory(val key: String, val label: String, val color: Long, val defaultMode: SegmentMode) {
    SPONSOR("sponsor", "Sponsor", 0xFF00D400, SegmentMode.SKIP),
    SELFPROMO("selfpromo", "Self promotion", 0xFFFFFF00, SegmentMode.SKIP),
    INTERACTION("interaction", "Like/subscribe reminder", 0xFFCC00FF, SegmentMode.SKIP),
    INTRO("intro", "Intro", 0xFF00FFFF, SegmentMode.ASK),
    OUTRO("outro", "Endcards / credits", 0xFF0202ED, SegmentMode.ASK),
    PREVIEW("preview", "Preview / recap", 0xFF008FD6, SegmentMode.ASK),
    MUSIC_OFFTOPIC("music_offtopic", "Non-music section", 0xFFFF9900, SegmentMode.SKIP),
    FILLER("filler", "Filler tangent", 0xFF7300FF, SegmentMode.OFF),
}

data class Settings(
    val theme: ThemeMode = ThemeMode.DARK,
    val dynamicColor: Boolean = false,
    val maxQuality: Int = 1080,
    val codec: Codec = Codec.AVC,
    val speed: Float = 1f,
    val autoplay: Boolean = true,
    val backgroundPlay: Boolean = true,
    val autoPip: Boolean = true,
    val resumePlayback: Boolean = true,
    val sponsorBlock: Boolean = true,
    val segmentModes: Map<SponsorCategory, SegmentMode> = SponsorCategory.entries.associateWith { it.defaultMode },
    val returnDislikes: Boolean = true,
    val hideShorts: Boolean = false,
    val hideWatched: Boolean = false,
    /** Preferred caption language ("" = device language). */
    val subtitleLanguage: String = "",
    val captionsOn: Boolean = true,
    val captionSize: CaptionSize = CaptionSize.NORMAL,
    val captionBackground: Boolean = true,
    val saveHistory: Boolean = true,
    val region: String = "US",
)

private val Context.dataStore by preferencesDataStore("settings")

class SettingsRepository(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic")
        val maxQuality = intPreferencesKey("max_quality")
        val codec = stringPreferencesKey("codec")
        val speed = floatPreferencesKey("speed")
        val autoplay = booleanPreferencesKey("autoplay")
        val background = booleanPreferencesKey("background")
        val pip = booleanPreferencesKey("pip")
        val resume = booleanPreferencesKey("resume")
        val sb = booleanPreferencesKey("sponsorblock")
        val dislikes = booleanPreferencesKey("dislikes")
        val hideShorts = booleanPreferencesKey("hide_shorts")
        val hideWatched = booleanPreferencesKey("hide_watched")
        val subLang = stringPreferencesKey("sub_lang")
        val captionsOn = booleanPreferencesKey("captions_on")
        val captionSize = stringPreferencesKey("caption_size")
        val captionBg = booleanPreferencesKey("caption_bg")
        val history = booleanPreferencesKey("history")
        val region = stringPreferencesKey("region")
        fun segment(c: SponsorCategory) = stringPreferencesKey("sb_${c.key}")
    }

    val settings: StateFlow<Settings> = context.dataStore.data.map { p -> p.toSettings() }
        .stateIn(scope, SharingStarted.Eagerly, Settings())

    private fun Preferences.toSettings(): Settings {
        val d = Settings()
        return Settings(
            theme = this[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.theme,
            dynamicColor = this[K.dynamic] ?: d.dynamicColor,
            maxQuality = this[K.maxQuality] ?: d.maxQuality,
            codec = this[K.codec]?.let { runCatching { Codec.valueOf(it) }.getOrNull() } ?: d.codec,
            speed = this[K.speed] ?: d.speed,
            autoplay = this[K.autoplay] ?: d.autoplay,
            backgroundPlay = this[K.background] ?: d.backgroundPlay,
            autoPip = this[K.pip] ?: d.autoPip,
            resumePlayback = this[K.resume] ?: d.resumePlayback,
            sponsorBlock = this[K.sb] ?: d.sponsorBlock,
            segmentModes = SponsorCategory.entries.associateWith { c ->
                this[K.segment(c)]?.let { runCatching { SegmentMode.valueOf(it) }.getOrNull() } ?: c.defaultMode
            },
            returnDislikes = this[K.dislikes] ?: d.returnDislikes,
            hideShorts = this[K.hideShorts] ?: d.hideShorts,
            hideWatched = this[K.hideWatched] ?: d.hideWatched,
            subtitleLanguage = this[K.subLang] ?: d.subtitleLanguage,
            captionsOn = this[K.captionsOn] ?: d.captionsOn,
            captionSize = this[K.captionSize]?.let { runCatching { CaptionSize.valueOf(it) }.getOrNull() } ?: d.captionSize,
            captionBackground = this[K.captionBg] ?: d.captionBackground,
            saveHistory = this[K.history] ?: d.saveHistory,
            region = this[K.region] ?: d.region,
        )
    }

    private fun <T> set(key: Preferences.Key<T>, value: T) {
        scope.launch { context.dataStore.edit { it[key] = value } }
    }

    fun setTheme(v: ThemeMode) = set(K.theme, v.name)
    fun setDynamicColor(v: Boolean) = set(K.dynamic, v)
    fun setMaxQuality(v: Int) = set(K.maxQuality, v)
    fun setCodec(v: Codec) = set(K.codec, v.name)
    fun setSpeed(v: Float) = set(K.speed, v)
    fun setAutoplay(v: Boolean) = set(K.autoplay, v)
    fun setBackgroundPlay(v: Boolean) = set(K.background, v)
    fun setAutoPip(v: Boolean) = set(K.pip, v)
    fun setResume(v: Boolean) = set(K.resume, v)
    fun setSponsorBlock(v: Boolean) = set(K.sb, v)
    fun setSegmentMode(c: SponsorCategory, m: SegmentMode) = set(K.segment(c), m.name)
    fun setReturnDislikes(v: Boolean) = set(K.dislikes, v)
    fun setHideShorts(v: Boolean) = set(K.hideShorts, v)
    fun setHideWatched(v: Boolean) = set(K.hideWatched, v)
    fun setSubtitleLanguage(v: String) = set(K.subLang, v)
    fun setCaptionsOn(v: Boolean) = set(K.captionsOn, v)
    fun setCaptionSize(v: CaptionSize) = set(K.captionSize, v.name)
    fun setCaptionBackground(v: Boolean) = set(K.captionBg, v)
    fun setSaveHistory(v: Boolean) = set(K.history, v)
    fun setRegion(v: String) = set(K.region, v)
}
