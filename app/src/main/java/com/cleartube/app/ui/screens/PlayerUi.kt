package com.cleartube.app.ui.screens

import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import androidx.media3.ui.SubtitleView
import com.cleartube.app.Graph
import com.cleartube.app.data.CaptionSize
import com.cleartube.app.data.model.Chapter
import com.cleartube.app.data.remote.SponsorSegment
import com.cleartube.app.player.NowPlaying
import com.cleartube.app.ui.components.formatMs
import kotlinx.coroutines.delay

/** Live snapshot of the shared player, updated by listener + a light position poll. */
class PlayerUiState {
    var playing by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var ended by mutableStateOf(false)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    var buffered by mutableLongStateOf(0L)
    var speed by mutableFloatStateOf(1f)
    var videoAspect by mutableFloatStateOf(16f / 9f)
}

@Composable
fun rememberPlayerUiState(): PlayerUiState {
    val p = Graph.player.exo
    val st = remember { PlayerUiState() }
    DisposableEffect(p) {
        fun sync() {
            st.playing = p.isPlaying
            st.buffering = p.playbackState == Player.STATE_BUFFERING
            st.ended = p.playbackState == Player.STATE_ENDED
            st.duration = p.duration.coerceAtLeast(0)
            st.speed = p.playbackParameters.speed
            val vs = p.videoSize
            if (vs.width > 0 && vs.height > 0) st.videoAspect = vs.width * vs.pixelWidthHeightRatio / vs.height
        }
        val l = object : Player.Listener { override fun onEvents(player: Player, events: Player.Events) = sync() }
        sync()
        p.addListener(l)
        onDispose { p.removeListener(l) }
    }
    LaunchedEffect(p) {
        while (true) {
            st.position = p.currentPosition
            st.buffered = p.bufferedPosition
            delay(if (st.playing) 250 else 500)
        }
    }
    return st
}

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoSurface(modifier: Modifier = Modifier, zoom: Boolean = false, captionScale: Float = 1f) {
    val ctx = LocalContext.current
    val settings by Graph.settings.settings.collectAsState()
    val view = remember {
        PlayerView(ctx).apply {
            useController = false
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            setShutterBackgroundColor(android.graphics.Color.BLACK)
            setKeepContentOnPlayerReset(true)
            keepScreenOn = true
            subtitleView?.setApplyEmbeddedStyles(false)
            subtitleView?.setApplyEmbeddedFontSizes(false)
        }
    }
    DisposableEffect(view) {
        view.player = Graph.player.exo
        onDispose { view.player = null }
    }
    AndroidView(
        factory = { view },
        modifier = modifier.background(Color.Black),
        update = {
            it.resizeMode = if (zoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
            it.subtitleView?.setStyle(
                CaptionStyleCompat(
                    android.graphics.Color.WHITE,
                    if (settings.captionBackground) 0xB3000000.toInt() else android.graphics.Color.TRANSPARENT,
                    android.graphics.Color.TRANSPARENT,
                    if (settings.captionBackground) CaptionStyleCompat.EDGE_TYPE_NONE else CaptionStyleCompat.EDGE_TYPE_OUTLINE,
                    android.graphics.Color.BLACK, null,
                ),
            )
            it.subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * settings.captionSize.scale * captionScale)
        },
    )
}

/**
 * The full player: video + overlay controls. Tap toggles controls, double-tap left/right seeks 10s,
 * horizontal drag scrubs, swipe-down (handled by the caller) minimizes.
 */
@Composable
fun PlayerBox(
    np: NowPlaying,
    fullscreen: Boolean,
    onToggleFullscreen: () -> Unit,
    onMinimize: () -> Unit,
    onPip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val st = rememberPlayerUiState()
    val exo = Graph.player.exo
    val skip by Graph.player.skipPrompt.collectAsState()
    var controls by remember { mutableStateOf(true) }
    var interaction by remember { mutableIntStateOf(0) }
    var seekFlash by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showSpeed by remember { mutableStateOf(false) }
    val captionsOn = Graph.settings.settings.collectAsState().value.captionsOn

    // Auto-hide controls while playing — but never while the speed chooser is open.
    LaunchedEffect(controls, interaction, st.playing, showSpeed) {
        if (controls && st.playing && !showSpeed) { delay(3500); controls = false }
    }
    var scrub by remember { mutableStateOf<Long?>(null) }


    LaunchedEffect(seekFlash) { if (seekFlash != null) { delay(600); seekFlash = null } }

    Box(
        modifier.background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { controls = !controls },
                    onDoubleTap = { o ->
                        val third = size.width / 3f
                        when {
                            o.x < third -> { exo.seekBack(); seekFlash = "« 10s" }
                            o.x > 2 * third -> { exo.seekForward(); seekFlash = "10s »" }
                            else -> if (exo.isPlaying) exo.pause() else exo.play()
                        }
                        interaction++
                    },
                )
            }
            .pointerInput(Unit) {
                var start = 0L
                detectHorizontalDragGestures(
                    onDragStart = { start = exo.currentPosition; scrub = start; controls = true },
                    onDragEnd = { scrub?.let(exo::seekTo); scrub = null; interaction++ },
                    onDragCancel = { scrub = null },
                ) { change, drag ->
                    change.consume()
                    val dur = exo.duration.takeIf { it > 0 } ?: return@detectHorizontalDragGestures
                    // Full-width drag ≈ 90 seconds (or the whole video if shorter).
                    val span = minOf(dur, 90_000L)
                    scrub = ((scrub ?: start) + (drag / size.width * span).toLong()).coerceIn(0, dur)
                }
            },
    ) {
        VideoSurface(Modifier.fillMaxSize(), zoom)

        if (np.loading || (st.buffering && !st.playing)) {
            CircularProgressIndicator(Modifier.align(Alignment.Center), color = Color.White)
        }
        np.error?.let { err ->
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Can't play this video", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(err, color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Button({ Graph.player.stop(); Graph.player.play(np.video) }, Modifier.padding(top = 8.dp)) { Text("Retry") }
            }
        }
        seekFlash?.let {
            Text(it, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.5f), CircleShape).padding(horizontal = 16.dp, vertical = 8.dp))
        }
        scrub?.let {
            Text("${formatMs(it)} / ${formatMs(st.duration)}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 20.sp,
                modifier = Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(8.dp)).padding(12.dp))
        }

        AnimatedVisibility(controls && np.error == null, Modifier.fillMaxSize(), enter = fadeIn(), exit = fadeOut()) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f))) {
                // Top bar
                Row(Modifier.fillMaxWidth().align(Alignment.TopStart).padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(if (fullscreen) onToggleFullscreen else onMinimize) {
                        Icon(if (fullscreen) Icons.AutoMirrored.Rounded.ArrowBack else Icons.Rounded.KeyboardArrowDown, "Minimize", tint = Color.White)
                    }
                    Text(
                        if (fullscreen) np.video.title else "", color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    )
                    if (fullscreen) IconButton({ zoom = !zoom }) { Icon(Icons.Rounded.AspectRatio, "Zoom", tint = Color.White) }
                    IconButton(onPip) { Icon(Icons.Rounded.PictureInPictureAlt, "Picture in picture", tint = Color.White) }
                    IconButton({ showSettings = true }) { Icon(Icons.Rounded.Settings, "Player settings", tint = Color.White) }
                }
                // Center transport
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ exo.seekBack(); interaction++ }, Modifier.size(48.dp)) {
                        Text("-10", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                    IconButton(
                        {
                            if (st.ended) { exo.seekTo(0); exo.play() } else if (exo.isPlaying) exo.pause() else exo.play()
                            interaction++
                        },
                        Modifier.size(64.dp).background(Color.Black.copy(alpha = 0.35f), CircleShape),
                    ) {
                        Icon(
                            when { st.ended -> Icons.Rounded.Replay; st.playing -> Icons.Rounded.Pause; else -> Icons.Rounded.PlayArrow },
                            "Play/pause", tint = Color.White, modifier = Modifier.size(44.dp),
                        )
                    }
                    IconButton({ Graph.player.playNext() }, Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(32.dp))
                    }
                }
                // Bottom bar
                Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val pos = scrub ?: st.position
                        Text(
                            if (np.video.isLive) "● LIVE" else "${formatMs(pos)} / ${formatMs(st.duration)}",
                            color = Color.White, fontSize = 12.sp,
                        )
                        val chapter = np.details?.chapters?.lastOrNull { it.startSec * 1000L <= pos }
                        if (chapter != null) Text("  •  ${chapter.title}", color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        else Box(Modifier.weight(1f))
                        // The two most-used controls get one-tap buttons right on the player.
                        QuickPill(if (st.speed == 1f) "1x" else "${st.speed}x".replace(".0x", "x"), active = st.speed != 1f) {
                            showSpeed = !showSpeed; interaction++
                        }
                        IconButton({ Graph.player.toggleCaptions(); interaction++ }, Modifier.size(40.dp)) {
                            Icon(
                                if (captionsOn) Icons.Rounded.ClosedCaption else Icons.Rounded.ClosedCaptionDisabled,
                                "Captions", tint = if (captionsOn) Color.White else Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(26.dp),
                            )
                        }
                        IconButton(onToggleFullscreen, Modifier.size(36.dp)) {
                            Icon(if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen, "Fullscreen", tint = Color.White)
                        }
                    }
                    if (!np.video.isLive) SeekBar(
                        position = scrub ?: st.position, duration = st.duration, buffered = st.buffered,
                        segments = np.segments, chapters = np.details?.chapters.orEmpty(),
                        onSeek = { scrub = it; interaction++ }, onSeekDone = { scrub?.let(exo::seekTo); scrub = null },
                    )
                }
            }
        }

        AnimatedVisibility(
            showSpeed && controls, Modifier.align(Alignment.BottomCenter).padding(bottom = 76.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            LazyRow(
                Modifier.background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(24.dp)).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(SPEEDS) { sp ->
                    val sel = sp == st.speed
                    Text(
                        "${sp}x".replace(".0x", "x"),
                        color = if (sel) Color.Black else Color.White, fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                        modifier = Modifier.clip(RoundedCornerShape(16.dp))
                            .background(if (sel) Color.White else Color.Transparent)
                            .clickable { Graph.player.setSpeed(sp); showSpeed = false; interaction++ }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    )
                }
            }
        }
        LaunchedEffect(controls) { if (!controls) showSpeed = false }

        // Thin progress line when controls are hidden (not in fullscreen)
        if (!controls && !fullscreen && st.duration > 0) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(2.dp).background(Color.White.copy(alpha = 0.25f))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth((st.position.toFloat() / st.duration).coerceIn(0f, 1f)).background(MaterialTheme.colorScheme.primary))
            }
        }

        skip?.let { seg ->
            Button(
                onClick = { Graph.player.skipCurrentSegment() },
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = if (controls) 64.dp else 16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
            ) { Text("Skip ${seg.sponsorCategory?.label?.lowercase() ?: "segment"} ›") }
        }
    }

    if (showSettings) PlayerSettingsSheet(np, onDismiss = { showSettings = false })
}

@Composable
private fun QuickPill(text: String, active: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (active) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp,
        modifier = Modifier.padding(horizontal = 4.dp).clip(RoundedCornerShape(14.dp))
            .background(if (active) Color.White else Color.White.copy(alpha = 0.18f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    )
}

@Composable
private fun SeekBar(
    position: Long, duration: Long, buffered: Long,
    segments: List<SponsorSegment>, chapters: List<Chapter>,
    onSeek: (Long) -> Unit, onSeekDone: () -> Unit,
) {
    val primary = MaterialTheme.colorScheme.primary
    val enabledCats = Graph.settings.settings.collectAsState().value
    fun frac(ms: Long) = if (duration <= 0) 0f else (ms.toFloat() / duration).coerceIn(0f, 1f)
    Canvas(
        Modifier.fillMaxWidth().height(28.dp)
            .pointerInput(duration) {
                detectTapGestures { o -> if (duration > 0) { onSeek((o.x / size.width * duration).toLong()); onSeekDone() } }
            }
            .pointerInput(duration) {
                detectHorizontalDragGestures(onDragEnd = onSeekDone) { change, _ ->
                    change.consume()
                    if (duration > 0) onSeek((change.position.x / size.width * duration).toLong().coerceIn(0, duration))
                }
            },
    ) {
        val y = size.height / 2
        val h = 4.dp.toPx()
        val r = CornerRadius(h / 2)
        drawRoundRect(Color.White.copy(alpha = 0.25f), Offset(0f, y - h / 2), Size(size.width, h), r)
        drawRoundRect(Color.White.copy(alpha = 0.45f), Offset(0f, y - h / 2), Size(size.width * frac(buffered), h), r)
        drawRoundRect(primary, Offset(0f, y - h / 2), Size(size.width * frac(position), h), r)
        if (enabledCats.sponsorBlock) segments.forEach { s ->
            val c = s.sponsorCategory ?: return@forEach
            val x0 = size.width * frac(s.startMs); val x1 = size.width * frac(s.endMs)
            drawRect(Color(c.color), Offset(x0, y - h / 2), Size((x1 - x0).coerceAtLeast(2f), h))
        }
        chapters.drop(1).forEach { ch ->
            val x = size.width * frac(ch.startSec * 1000L)
            drawRect(Color.Black, Offset(x - 1f, y - h / 2), Size(2f, h))
        }
        drawCircle(primary, 7.dp.toPx(), Offset(size.width * frac(position), y))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettingsSheet(np: NowPlaying, onDismiss: () -> Unit) {
    var page by remember { mutableStateOf("root") }
    val loop by Graph.player.loop.collectAsState()
    val sleepAt by Graph.player.sleepAt.collectAsState()
    val settings by Graph.settings.settings.collectAsState()
    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(Modifier.padding(bottom = 24.dp)) {
            when (page) {
                "root" -> {
                    item { SheetRow(Icons.Rounded.HighQuality, "Quality", np.quality ?: "Auto") { page = "quality" } }
                    item { SheetRow(Icons.Rounded.Translate, "Caption language", np.subtitle?.label ?: "None available") { page = "captions" } }
                    item { SheetRow(Icons.Rounded.FormatSize, "Caption size", settings.captionSize.label) { page = "size" } }
                    item { SheetRow(Icons.Rounded.Repeat, "Loop video", if (loop) "On" else "Off") { Graph.player.toggleLoop() } }
                    item {
                        SheetRow(Icons.Rounded.Bedtime, "Sleep timer",
                            sleepAt?.let { "Ends in ${((it - System.currentTimeMillis()) / 60_000) + 1} min" } ?: "Off") { page = "sleep" }
                    }
                }
                "quality" -> items(np.details?.qualities.orEmpty()) { q ->
                    Radio("${q.label}  ·  ${q.codec}", q.label == np.quality) { Graph.player.setQuality(q.label); onDismiss() }
                }
                "captions" -> {
                    val choices = Graph.player.captionChoices()
                    if (choices.isEmpty()) item { ListItem(headlineContent = { Text("This video has no captions") }) }
                    items(choices) { t ->
                        Radio(t.label, t.url == np.subtitle?.url) { Graph.player.setSubtitle(t); onDismiss() }
                    }
                }
                "size" -> {
                    items(CaptionSize.entries) { c -> Radio(c.label, c == settings.captionSize) { Graph.settings.setCaptionSize(c) } }
                    item {
                        ListItem(
                            headlineContent = { Text("Dark background behind captions") },
                            trailingContent = { androidx.compose.material3.Switch(settings.captionBackground, Graph.settings::setCaptionBackground) },
                        )
                    }
                }
                "sleep" -> items(listOf(null, 10, 15, 30, 45, 60, 90)) { m ->
                    Radio(m?.let { "$it minutes" } ?: "Off", false) { Graph.player.setSleepTimer(m); onDismiss() }
                }
            }
        }
    }
}

@Composable
private fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, value: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        leadingContent = { Icon(icon, null) },
        trailingContent = { Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun Radio(label: String, selected: Boolean, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(label) },
        leadingContent = { RadioButton(selected, null) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}
