package com.cleartube.app

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import com.cleartube.app.data.Library
import com.cleartube.app.data.SettingsRepository
import com.cleartube.app.data.auth.GoogleAuth
import com.cleartube.app.data.local.AppDatabase
import com.cleartube.app.data.remote.OkHttpDownloader
import com.cleartube.app.data.remote.YouTubeDataApi
import com.cleartube.app.player.PlayerController
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

/** Tiny manual dependency container — the app is small enough not to need a DI framework. */
object Graph {
    lateinit var app: Application; private set
    lateinit var settings: SettingsRepository; private set
    lateinit var auth: GoogleAuth; private set
    lateinit var dataApi: YouTubeDataApi; private set
    lateinit var library: Library; private set
    lateinit var player: PlayerController; private set

    fun init(app: Application) {
        this.app = app
        settings = SettingsRepository(app)
        auth = GoogleAuth(app)
        dataApi = YouTubeDataApi(auth)
        library = Library(AppDatabase.create(app).library(), auth, dataApi)
        val locale = Locale.getDefault()
        NewPipe.init(
            OkHttpDownloader(),
            Localization.fromLocale(locale),
            ContentCountry(settings.settings.value.region.ifBlank { locale.country.ifBlank { "US" } }),
        )
        player = PlayerController(app, settings, library)
    }
}

class ClearTubeApp : Application(), ImageLoaderFactory {
    // Every image fades in instead of popping, and thumbnails are cached on disk.
    override fun newImageLoader() = ImageLoader.Builder(this)
        .crossfade(250)
        .okHttpClient(com.cleartube.app.data.remote.Http.client)
        .build()

    override fun onCreate() {
        super.onCreate()
        Graph.init(this)
    }
}
