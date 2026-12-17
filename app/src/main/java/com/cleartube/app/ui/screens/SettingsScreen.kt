package com.cleartube.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.cleartube.app.Graph
import com.cleartube.app.data.CaptionSize
import com.cleartube.app.data.Codec
import com.cleartube.app.data.SegmentMode
import com.cleartube.app.data.SponsorCategory
import com.cleartube.app.data.ThemeMode
import kotlinx.coroutines.launch

val QUALITIES = listOf(144, 240, 360, 480, 720, 1080, 1440, 2160, 4320)
fun qualityLabel(h: Int) = when (h) { 2160 -> "4K"; 4320 -> "8K"; 1440 -> "1440p (2K)"; else -> "${h}p" }

val SPEEDS = listOf(0.25f, 0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f, 2.5f, 3f)

@Composable
fun SettingsScreen(showMessage: (String) -> Unit) {
    val s by Graph.settings.settings.collectAsState()
    val repo = Graph.settings
    val scope = rememberCoroutineScope()

    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        item { Header("Appearance") }
        item { Choice("Theme", s.theme, ThemeMode.entries, { it.label }, repo::setTheme) }
        item { Toggle("Material You colors", "Match your wallpaper (Android 12+)", s.dynamicColor, repo::setDynamicColor) }

        item { Header("Playback") }
        item { Choice("Preferred max quality", s.maxQuality, QUALITIES, ::qualityLabel, repo::setMaxQuality) }
        item { Choice("Preferred video codec", s.codec, Codec.entries, { it.label }, repo::setCodec) }
        item { Choice("Default speed", s.speed, SPEEDS, { "${it}x".replace(".0x", "x") }, repo::setSpeed) }
        item { Toggle("Autoplay next video", "Play a related video when one ends", s.autoplay, repo::setAutoplay) }
        item { Toggle("Background playback", "Keep audio playing when you leave the app or lock the screen", s.backgroundPlay, repo::setBackgroundPlay) }
        item { Toggle("Picture-in-picture", "Shrink the video to a floating window when you go home", s.autoPip, repo::setAutoPip) }
        item { Toggle("Resume where you left off", null, s.resumePlayback, repo::setResume) }

        item { Header("Captions") }
        item { Toggle("Show captions", "Turn on automatically for every video (CC button on the player toggles this)", s.captionsOn, repo::setCaptionsOn) }
        item {
            Choice("Caption language", s.subtitleLanguage, CAPTION_LANGS.map { it.first }, { code ->
                CAPTION_LANGS.first { it.first == code }.second
            }, repo::setSubtitleLanguage)
        }
        item { Choice("Caption size", s.captionSize, CaptionSize.entries, { it.label }, repo::setCaptionSize) }
        item { Toggle("Caption background", "Dark box behind text for readability", s.captionBackground, repo::setCaptionBackground) }

        item { Header("SponsorBlock") }
        item { Toggle("Enable SponsorBlock", "Skip sponsors, intros and more using crowd-sourced segments from sponsor.ajay.app", s.sponsorBlock, repo::setSponsorBlock) }
        if (s.sponsorBlock) SponsorCategory.entries.forEach { cat ->
            item(key = cat.key) {
                Choice(
                    cat.label, s.segmentModes[cat] ?: cat.defaultMode, SegmentMode.entries, { it.label },
                    { repo.setSegmentMode(cat, it) },
                    leading = { Box(Modifier.size(12.dp).background(Color(cat.color), CircleShape)) },
                )
            }
        }

        item { Header("Feeds") }
        item { Toggle("Return YouTube Dislike", "Show dislike counts from returnyoutubedislike.com", s.returnDislikes, repo::setReturnDislikes) }
        item { Toggle("Hide Shorts", "Remove Shorts from home, search and subscription feeds", s.hideShorts, repo::setHideShorts) }
        item { Toggle("Hide watched videos", "In the subscriptions feed", s.hideWatched, repo::setHideWatched) }
        item { Choice("Content region", s.region, REGIONS, { it }, { repo.setRegion(it); showMessage("Restart the app to apply") }) }

        item { Header("Privacy") }
        item { Toggle("Save watch history", null, s.saveHistory, repo::setSaveHistory) }
        item {
            ListItem(
                headlineContent = { Text("Clear watch history") },
                modifier = Modifier.clickable { scope.launch { Graph.library.clearHistory(); showMessage("Watch history cleared") } },
            )
        }
        item {
            ListItem(
                headlineContent = { Text("Clear search history") },
                modifier = Modifier.clickable { scope.launch { Graph.library.clearSearches(); showMessage("Search history cleared") } },
            )
        }

        item { Header("About") }
        item {
            ListItem(
                headlineContent = { Text("ClearTube 1.0") },
                supportingContent = { Text("Ad-free YouTube client. Streams extracted with NewPipeExtractor; segments by SponsorBlock; dislikes by Return YouTube Dislike.") },
            )
        }
    }
}

private val CAPTION_LANGS = listOf("" to "Device language") + listOf(
    "en", "es", "fr", "de", "it", "pt", "nl", "ru", "uk", "pl", "tr", "ar", "hi", "bn", "ur", "ta", "te", "ml",
    "ja", "ko", "zh-Hans", "zh-Hant", "id", "vi", "th", "fil", "sv", "no", "da", "fi", "el", "he", "cs", "ro", "hu",
).map { it to java.util.Locale.forLanguageTag(it).getDisplayName(java.util.Locale.getDefault()) }

private val REGIONS = listOf("US", "GB", "CA", "AU", "IN", "DE", "FR", "ES", "IT", "NL", "BR", "MX", "JP", "KR", "ID", "PH", "PL", "TR", "RU", "UA", "SE", "IE", "NZ", "ZA", "SG")

@Composable
private fun Header(text: String) {
    Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 4.dp))
}

@Composable
private fun Toggle(title: String, sub: String?, value: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = sub?.let { { Text(it) } },
        trailingContent = { Switch(value, onChange) },
        modifier = Modifier.clickable { onChange(!value) },
    )
}

@Composable
private fun <T> Choice(
    title: String, value: T, options: List<T>, label: (T) -> String, onChange: (T) -> Unit,
    leading: (@Composable () -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(label(value)) },
        leadingContent = leading,
        modifier = Modifier.clickable { open = true },
    )
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(title) },
        text = {
            LazyColumn {
                options.forEach { o ->
                    item {
                        ListItem(
                            headlineContent = { Text(label(o)) },
                            leadingContent = { RadioButton(o == value, null) },
                            modifier = Modifier.clickable { onChange(o); open = false },
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton({ open = false }) { Text("Close") } },
    )
}
