package com.cleartube.app.player

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.cleartube.app.Graph
import com.cleartube.app.MainActivity

/** Hosts the media session: lock-screen / notification controls and background playback. */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, Graph.player.sessionPlayer)
            .setSessionActivity(open)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = Graph.player.exo
        if (!p.playWhenReady || p.mediaItemCount == 0 || !Graph.settings.settings.value.backgroundPlay) {
            Graph.player.stop()
            stopSelf()
        }
    }

    override fun onDestroy() {
        // The player itself is app-scoped and outlives the service.
        session?.release()
        session = null
        super.onDestroy()
    }
}
