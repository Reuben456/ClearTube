package com.cleartube.app.ui.nav

import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import coil.compose.AsyncImage
import com.cleartube.app.Graph
import com.cleartube.app.MainActivity
import com.cleartube.app.data.model.VideoItem
import com.cleartube.app.data.model.videoIdFromUrl
import com.cleartube.app.data.model.watchUrl
import com.cleartube.app.player.NowPlaying
import com.cleartube.app.ui.components.ItemActions
import com.cleartube.app.ui.screens.AccountScreen
import com.cleartube.app.ui.screens.ChannelScreen
import com.cleartube.app.ui.screens.HistoryScreen
import com.cleartube.app.ui.screens.HomeScreen
import com.cleartube.app.ui.screens.LibraryScreen
import com.cleartube.app.ui.screens.MiniPlayer
import com.cleartube.app.ui.screens.MyPlaylistScreen
import com.cleartube.app.ui.screens.PlayerBox
import com.cleartube.app.ui.screens.PlaylistScreen
import com.cleartube.app.ui.screens.QueueScreen
import com.cleartube.app.ui.screens.SearchScreen
import com.cleartube.app.ui.screens.SettingsScreen
import com.cleartube.app.ui.screens.SubscribeButton
import com.cleartube.app.ui.screens.SubscriptionsScreen
import com.cleartube.app.ui.screens.VideoSurface
import com.cleartube.app.ui.screens.WatchDetails
import com.cleartube.app.ui.screens.WatchLaterScreen
import com.cleartube.app.ui.theme.Brand
import com.cleartube.app.ui.theme.ClearTubeTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private data class Tab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)
private val TABS = listOf(
    Tab("home", "Home", Icons.Rounded.Home),
    Tab("subs", "Subscriptions", Icons.Rounded.Subscriptions),
    Tab("library", "Library", Icons.Rounded.VideoLibrary),
)
private val TITLES = mapOf(
    "account" to "Account", "settings" to "Settings", "history" to "History",
    "watchlater" to "Watch later", "queue" to "Queue", "channel" to "", "playlist" to "", "myplaylist" to "",
)

private fun enc(s: String) = Uri.encode(s)

@Composable
fun AppRoot(activity: MainActivity) {
    val settings by Graph.settings.settings.collectAsState()
    ClearTubeTheme(settings.theme, settings.dynamicColor) { AppContent(activity) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppContent(activity: MainActivity) {
    val nav = rememberNavController()
    val settings by Graph.settings.settings.collectAsState()
    val np by Graph.player.nowPlaying.collectAsState()
    val account by Graph.auth.account.collectAsState()
    var expanded by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val showMessage: (String) -> Unit = { msg -> scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) } }

    LaunchedEffect(Unit) { Graph.player.messages.collect(showMessage) }
    LaunchedEffect(np == null) { if (np == null) expanded = false }

    val actions = remember(nav) {
        ItemActions(
            play = { Graph.player.play(it); expanded = true },
            openChannel = { expanded = false; nav.navigate("channel?url=${enc(it)}") },
            openPlaylist = { expanded = false; nav.navigate("playlist?url=${enc(it)}") },
            enqueue = { Graph.player.enqueue(it) },
            toggleWatchLater = { v ->
                scope.launch { showMessage(if (Graph.library.toggleWatchLater(v)) "Saved to Watch later" else "Removed from Watch later") }
            },
            share = { url ->
                activity.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, url), null))
            },
        )
    }

    // Links shared to the app / opened from the browser
    val link by activity.pendingLink.collectAsState()
    LaunchedEffect(link) {
        val l = link ?: return@LaunchedEffect
        activity.pendingLink.value = null
        val id = videoIdFromUrl(l)
        when {
            id != null -> actions.play(VideoItem(watchUrl(id), "", null, "", null, null, 0, -1, null))
            "list=" in l -> actions.openPlaylist(l)
            Regex("""/(channel|c|user)/|/@""").containsMatchIn(l) -> actions.openChannel(l)
            else -> showMessage("Unsupported link")
        }
    }

    if (activity.inPip.value) {
        Box(Modifier.fillMaxSize().background(Color.Black)) { VideoSurface(Modifier.fillMaxSize()) }
        return
    }

    val topActions: @Composable () -> Unit = {
        IconButton({ nav.navigate("search") }) { Icon(Icons.Rounded.Search, "Search") }
        IconButton({ nav.navigate("settings") }) { Icon(Icons.Rounded.Settings, "Settings") }
        IconButton({ nav.navigate("account") }) {
            val acc = account
            if (acc?.picture != null) AsyncImage(acc.picture, "Account", Modifier.size(28.dp).clip(CircleShape))
            else Icon(Icons.Rounded.AccountCircle, "Account")
        }
    }

    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route?.substringBefore('?') ?: "home"
    val topLevel = TABS.any { it.route == route }

    Box(Modifier.fillMaxSize()) {
        Scaffold(
            topBar = {
                if (route != "search" && route != "home") TopAppBar(
                    title = {
                        if (topLevel) Box(contentAlignment = Alignment.CenterStart) {
                            androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.PlayCircle, null, tint = Brand, modifier = Modifier.size(28.dp))
                                Text(" ClearTube", fontWeight = FontWeight.Black)
                            }
                        } else Text(TITLES[route].orEmpty())
                    },
                    navigationIcon = {
                        if (!topLevel) IconButton({ nav.popBackStack() }) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                    },
                    actions = {
                        if (topLevel) topActions() else IconButton({ nav.navigate("search") }) { Icon(Icons.Rounded.Search, "Search") }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                )
            },
            bottomBar = {
                Column {
                    val current = np
                    if (current != null && !expanded) MiniPlayer(current, onExpand = { expanded = true })
                    if (route != "search") NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
                        TABS.forEach { t ->
                            NavigationBarItem(
                                selected = route == t.route,
                                onClick = { navigateTab(nav, t.route) },
                                icon = { Icon(t.icon, null) },
                                label = { Text(t.label, style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                            )
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            NavHost(
                nav, startDestination = "home",
                modifier = Modifier.padding(
                    top = if (route == "home") 0.dp else padding.calculateTopPadding(),
                    bottom = padding.calculateBottomPadding(),
                ),
                enterTransition = { fadeIn(tween(220)) + slideInHorizontally(tween(260)) { it / 12 } },
                exitTransition = { fadeOut(tween(180)) },
                popEnterTransition = { fadeIn(tween(220)) },
                popExitTransition = { fadeOut(tween(180)) + slideOutHorizontally(tween(260)) { it / 12 } },
            ) {
                composable("home") { HomeScreen(actions, settings.hideShorts, topActions) }
                composable("subs") {
                    SubscriptionsScreen(actions, settings.hideShorts, settings.hideWatched) { nav.navigate("account") }
                }
                composable("library") {
                    LibraryScreen(
                        actions,
                        openHistory = { nav.navigate("history") },
                        openWatchLater = { nav.navigate("watchlater") },
                        openMyPlaylist = { id, title -> nav.navigate("myplaylist?id=${enc(id)}&title=${enc(title)}") },
                        openQueue = { nav.navigate("queue") },
                    )
                }
                composable("search") { SearchScreen(actions, settings.hideShorts) { nav.popBackStack() } }
                composable("account") { AccountScreen(showMessage) }
                composable("settings") { SettingsScreen(showMessage) }
                composable("history") { HistoryScreen(actions) }
                composable("watchlater") { WatchLaterScreen(actions) }
                composable("queue") { QueueScreen(actions) }
                composable("channel?url={url}") { e ->
                    val url = e.arguments?.getString("url").orEmpty()
                    ChannelScreen(url, actions) { d ->
                        val subs by Graph.library.subscriptions.collectAsState()
                        val subscribed = remember(subs, d.url) { Graph.library.isSubscribed(d.url) }
                        SubscribeButton(d.url, d.name, d.avatar, subscribed, showMessage)
                    }
                }
                composable("playlist?url={url}") { e -> PlaylistScreen(e.arguments?.getString("url").orEmpty(), actions) }
                composable("myplaylist?id={id}&title={title}") { e ->
                    MyPlaylistScreen(e.arguments?.getString("id").orEmpty(), e.arguments?.getString("title").orEmpty(), actions)
                }
            }
        }

        val current = np
        AnimatedVisibility(
            visible = current != null && expanded,
            enter = slideInVertically(tween(320)) { it } + fadeIn(tween(200)), exit = slideOutVertically(tween(280)) { it } + fadeOut(tween(200)),
        ) {
            if (current != null) WatchOverlay(activity, current, actions, showMessage, onMinimize = { expanded = false })
        }
    }
}

private fun navigateTab(nav: NavHostController, route: String) {
    nav.navigate(route) {
        popUpTo(nav.graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun WatchOverlay(
    activity: MainActivity,
    np: NowPlaying,
    actions: ItemActions,
    showMessage: (String) -> Unit,
    onMinimize: () -> Unit,
) {
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var requested by remember { mutableStateOf(false) }
    var exitRequestAt by remember { mutableStateOf(0L) }
    val fullscreen = requested || landscape

    // Immersive mode while fullscreen
    LaunchedEffect(fullscreen) {
        val ctl = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (fullscreen) {
            ctl.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            ctl.hide(WindowInsetsCompat.Type.systemBars())
        } else ctl.show(WindowInsetsCompat.Type.systemBars())
    }
    // After leaving fullscreen we pin portrait briefly, then hand rotation back to the sensor.
    LaunchedEffect(exitRequestAt) {
        if (exitRequestAt > 0) { delay(2500); activity.setOrientation(null) }
    }
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            activity.setOrientation(null)
            WindowCompat.getInsetsController(activity.window, activity.window.decorView).show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val toggleFullscreen = {
        if (fullscreen) {
            requested = false
            activity.setOrientation(false)
            exitRequestAt = System.currentTimeMillis()
        } else {
            requested = true
            val vs = Graph.player.exo.videoSize
            val portraitVideo = vs.height > vs.width && vs.width > 0
            if (!portraitVideo) activity.setOrientation(true)
        }
    }

    BackHandler { if (fullscreen) toggleFullscreen() else onMinimize() }

    var dragTotal by remember { mutableStateOf(0f) }
    val swipeDown = Modifier.pointerInput(fullscreen) {
        detectVerticalDragGestures(
            onDragStart = { dragTotal = 0f },
            onDragEnd = {
                if (dragTotal > 120) { if (fullscreen) toggleFullscreen() else onMinimize() }
                else if (dragTotal < -120 && !fullscreen) toggleFullscreen()
            },
        ) { _, dy -> dragTotal += dy }
    }

    androidx.compose.material3.Surface(
        Modifier.fillMaxSize(),
        color = if (fullscreen) Color.Black else MaterialTheme.colorScheme.background,
    ) {
        if (fullscreen) {
            PlayerBox(np, true, toggleFullscreen, onMinimize, activity::enterPip, Modifier.fillMaxSize().then(swipeDown))
        } else {
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.background(Color.Black).statusBarsPadding()) {
                    PlayerBox(np, false, toggleFullscreen, onMinimize, activity::enterPip,
                        Modifier.fillMaxWidth().aspectRatio(16f / 9f).then(swipeDown))
                }
                WatchDetails(np, actions, showMessage, Modifier.weight(1f).navigationBarsPadding())
            }
        }
    }
}
