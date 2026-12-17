package com.cleartube.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.cleartube.app.Graph
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.data.remote.SearchFilter
import com.cleartube.app.data.remote.YouTubeRepository
import com.cleartube.app.ui.components.ItemActions
import com.cleartube.app.ui.components.Shimmer
import com.cleartube.app.ui.components.Thumbnail
import com.cleartube.app.ui.components.joinDot
import com.cleartube.app.ui.components.views
import com.cleartube.app.ui.theme.Brand
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A titled horizontal shelf on the home screen. */
class Shelf(val title: String, private val loader: suspend () -> List<VideoItem>) {
    var items by mutableStateOf<List<VideoItem>>(emptyList())
    var loading by mutableStateOf(true)
    suspend fun load() {
        loading = true
        items = runCatching { loader() }.getOrDefault(emptyList())
        loading = false
    }
}

class HomeVm : ViewModel() {
    val shelves = mutableStateListOf<Shelf>()
    var hero by mutableStateOf<List<VideoItem>>(emptyList()); private set
    var refreshing by mutableStateOf(false); private set

    init { refresh() }

    fun refresh() {
        val lib = Graph.library
        val hasPersonal = lib.history.value.isNotEmpty() || lib.subscriptions.value.isNotEmpty()
        val list = buildList {
            if (hasPersonal) add(Shelf("Picked for you") { forYou() })
            if (lib.subscriptions.value.isNotEmpty()) add(Shelf("New from your subscriptions") {
                YouTubeRepository.subscriptionFeed(lib.subscriptions.value.shuffled().take(40).map { it.url }, perChannel = 3).take(30)
            })
            add(Shelf("Trending now") { trending() })
            add(Shelf("Trending in music") { kioskOr("trending_music", "official music video") })
            add(Shelf("Live now") { kioskOr("live", "live now") })
            add(Shelf("Trending in gaming") { kioskOr("trending_gaming", "gaming") })
            add(Shelf("Top podcast episodes") { kioskOr("trending_podcasts_episodes", "podcast episode") })
            add(Shelf("Movies & shows") { kioskOr("trending_movies_and_shows", "official trailer") })
            CATEGORIES.forEach { (title, q) -> add(Shelf(title) { search(q) }) }
        }
        shelves.clear(); shelves.addAll(list)
        refreshing = true
        viewModelScope.launch {
            coroutineScope { list.forEach { s -> launch { s.load(); pickHero() } } }
            refreshing = false
        }
    }

    /** The carousel shows Trending; other shelves are only used if Trending turns out to be empty. */
    private fun pickHero() {
        if (hero.isNotEmpty()) return
        val trending = shelves.firstOrNull { it.title == "Trending now" }
        val source = when {
            trending != null && trending.items.isNotEmpty() -> trending
            trending != null && trending.loading -> return
            else -> shelves.firstOrNull { s -> s.items.count { !it.isLive } >= 3 } ?: return
        }
        hero = source.items.filter { !it.isShort && !it.isLive }.take(6)
    }

    companion object {
        val CATEGORIES = listOf(
            "In the news" to "news today", "Sports highlights" to "sports highlights", "Learn something" to "explained",
        )
    }
}

private suspend fun search(q: String) =
    YouTubeRepository.search(q, SearchFilter.VIDEOS).items.filterIsInstance<VideoItem>()

private suspend fun trending(): List<VideoItem> =
    runCatching { YouTubeRepository.trending().filterIsInstance<VideoItem>() }.getOrNull()?.ifEmpty { null }
        ?: search("popular music video this week")

private suspend fun kioskOr(id: String, fallbackQuery: String): List<VideoItem> =
    runCatching { YouTubeRepository.kiosk(id).filterIsInstance<VideoItem>() }.getOrNull()?.ifEmpty { null }
        ?: search(fallbackQuery)

/** Account-free recommendations: related to what you watched recently plus new uploads from subscriptions. */
private suspend fun forYou(): List<VideoItem> = coroutineScope {
    val lib = Graph.library
    val recent = lib.history.value.take(4)
    val related = recent.map { h ->
        async { runCatching { YouTubeRepository.videoDetails(h.url).related.filterIsInstance<VideoItem>() }.getOrDefault(emptyList()) }
    }.awaitAll()
    val watched = lib.history.value.map { it.url }.toSet()
    val out = LinkedHashMap<String, VideoItem>()
    val max = related.maxOfOrNull { it.size } ?: 0
    for (i in 0 until max) for (l in related) l.getOrNull(i)?.let { if (it.url !in watched) out.putIfAbsent(it.url, it) }
    out.values.take(30)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    actions: ItemActions,
    hideShorts: Boolean,
    topBarActions: @Composable () -> Unit,
) {
    val vm = viewModel { HomeVm() }
    val history by Graph.library.history.collectAsState()
    val continueWatching = remember(history) { history.filter { it.progress in 0.03f..0.95f }.take(15) }
    val listState = rememberLazyListState()

    PullToRefreshBox(vm.refreshing && vm.shelves.all { !it.loading }, onRefresh = vm::refresh, Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "hero") {
                val offset = if (listState.firstVisibleItemIndex == 0) listState.firstVisibleItemScrollOffset else 0
                Hero(vm.hero, actions, parallax = offset)
            }
            if (continueWatching.isNotEmpty()) item(key = "continue") {
                ShelfRow("Continue watching", loading = false, items = continueWatching.map { it.toVideo() }, actions = actions,
                    progress = continueWatching.associate { it.url to it.progress })
            }
            vm.shelves.forEach { shelf ->
                item(key = shelf.title) {
                    val items = if (hideShorts) shelf.items.filterNot { it.isShort } else shelf.items
                    if (shelf.loading || items.isNotEmpty()) ShelfRow(shelf.title, shelf.loading, items, actions)
                }
            }
        }
        // Floating top bar that fades to solid as you scroll past the hero.
        val solid by remember {
            derivedStateOf {
                if (listState.firstVisibleItemIndex > 0) 1f
                else (listState.firstVisibleItemScrollOffset / 600f).coerceIn(0f, 1f)
            }
        }
        val bg = MaterialTheme.colorScheme.background
        Row(
            Modifier.fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(bg.copy(alpha = 0.55f + 0.45f * solid), bg.copy(alpha = 0.95f * solid)),
                    ),
                )
                .statusBarsPadding()
                .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.PlayCircle, null, tint = Brand, modifier = Modifier.size(28.dp))
            Text(" ClearTube", fontWeight = FontWeight.Black, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            topBarActions()
        }
    }
}

@Composable
private fun Hero(items: List<VideoItem>, actions: ItemActions, parallax: Int) {
    val bg = MaterialTheme.colorScheme.background
    Box(Modifier.fillMaxWidth().height(500.dp).clip(RoundedCornerShape(0.dp))) {
        if (items.isEmpty()) {
            Shimmer(Modifier.fillMaxSize())
            return@Box
        }
        val pager = rememberPagerState { items.size }
        LaunchedEffect(pager, items) {
            while (true) {
                delay(7000)
                if (!pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % items.size, animationSpec = tween(700))
            }
        }
        HorizontalPager(pager, Modifier.fillMaxSize()) { page ->
            val v = items[page]
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = v.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize().graphicsLayer { translationY = parallax * 0.45f },
                )
                Box(
                    Modifier.fillMaxSize().background(
                        Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.35f), 0.35f to Color.Transparent, 0.62f to bg.copy(alpha = 0.55f), 1f to bg),
                    ),
                )
                Column(Modifier.align(Alignment.BottomStart).padding(start = 20.dp, end = 20.dp, bottom = 34.dp)) {
                    Text(
                        if (v.isLive) "● LIVE" else "FEATURED", color = Brand,
                        style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold,
                    )
                    Text(
                        v.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        joinDot(v.uploader, views(v.viewCount), v.uploadedText),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, modifier = Modifier.padding(top = 6.dp),
                    )
                    Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            { actions.play(v) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                            contentPadding = PaddingValues(horizontal = 22.dp),
                        ) { Icon(Icons.Rounded.PlayArrow, null); Text(" Play", fontWeight = FontWeight.Bold) }
                        val saved = Graph.library.watchLater.collectAsState().value.any { it.url == v.url }
                        HeroGhostButton(if (saved) Icons.Rounded.Check else Icons.Rounded.Add, if (saved) "Saved" else "Watch later") {
                            actions.toggleWatchLater(v)
                        }
                    }
                }
            }
        }
        // Page indicator
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(items.size) { i ->
                val active = i == pager.currentPage
                val w by animateFloatAsState(if (active) 18f else 6f, label = "dot")
                Box(Modifier.height(6.dp).width(w.dp).clip(CircleShape).background(if (active) Color.White else Color.White.copy(alpha = 0.35f)))
            }
        }
    }
}

@Composable
private fun HeroGhostButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Button(
        onClick,
        colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.18f), contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 18.dp),
    ) { Icon(icon, null); Text(" $label") }
}

@Composable
private fun ShelfRow(
    title: String,
    loading: Boolean,
    items: List<VideoItem>,
    actions: ItemActions,
    progress: Map<String, Float> = emptyMap(),
) {
    Column(Modifier.padding(top = 18.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(10.dp))
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (loading && items.isEmpty()) {
                items(4) { Shimmer(Modifier.width(240.dp).aspectRatio(16f / 9f)) }
            } else {
                items(items, key = { it.url }) { v -> PosterCard(v, actions, progress[v.url]) }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterCard(v: VideoItem, actions: ItemActions, progress: Float?) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f, label = "press")
    Column(
        Modifier.width(240.dp)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .combinedClickable(
                interactionSource = interaction, indication = null,
                onClick = { actions.play(v) }, onLongClick = { actions.enqueue(v) },
            ),
    ) {
        Thumbnail(v.thumbnail, v.durationSec, v.isLive, Modifier.fillMaxWidth(), progress)
        Text(v.title, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
        Text(v.uploader, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}
