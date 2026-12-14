package com.example.floatlauncher

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class NotifService : NotificationListenerService() {
    private val main = Handler(Looper.getMainLooper())
    private val controllers = mutableListOf<MediaController>()
    private val cb = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            publish()
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            publish()
        }
    }
    private val sessionsListener =
        MediaSessionManager.OnActiveSessionsChangedListener { list -> attach(list) }

    override fun onListenerConnected() {
        super.onListenerConnected()
        runCatching {
            val m = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            val cn = ComponentName(this, NotifService::class.java)
            m.addOnActiveSessionsChangedListener(sessionsListener, cn)
            attach(m.getActiveSessions(cn))
        }
    }

    override fun onListenerDisconnected() {
        runCatching {
            val m = getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
            m.removeOnActiveSessionsChangedListener(sessionsListener)
        }
        controllers.forEach { runCatching { it.unregisterCallback(cb) } }
        controllers.clear()
        super.onListenerDisconnected()
    }

    private fun attach(list: List<MediaController>?) {
        controllers.forEach { runCatching { it.unregisterCallback(cb) } }
        controllers.clear()
        list?.forEach {
            runCatching {
                it.registerCallback(cb)
                controllers.add(it)
            }
        }
        publish()
    }

    private fun publish() {
        val c = controllers.firstOrNull {
            it.packageName != packageName && it.playbackState?.state == PlaybackState.STATE_PLAYING
        }
        if (c == null) {
            main.post { OverlayService.instance?.onWatching("", "", "", false) }
            return
        }
        val md = c.metadata
        val title = md?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: md?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE) ?: ""
        val artist = md?.getString(MediaMetadata.METADATA_KEY_ARTIST) ?: ""
        val pm = packageManager
        val app = runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(c.packageName, 0)).toString()
        }.getOrDefault(c.packageName)
        main.post { OverlayService.instance?.onWatching(app, title, artist, title.isNotEmpty()) }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val n = sbn.notification
        if (sbn.packageName == packageName) return
        if ((n.flags and Notification.FLAG_ONGOING_EVENT) != 0) return
        if ((n.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return
        if (n.category == Notification.CATEGORY_TRANSPORT) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString() ?: return
        val text = ex.getCharSequence(Notification.EXTRA_TEXT)?.toString() ?: ""
        val pm = packageManager
        val app = runCatching {
            pm.getApplicationLabel(pm.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        val icon = runCatching { n.getLargeIcon()?.loadDrawable(this) }.getOrNull()
            ?: runCatching { pm.getApplicationIcon(sbn.packageName) }.getOrNull()
        val pi = n.contentIntent
        val reply = n.actions?.firstOrNull { a ->
            a.remoteInputs != null && a.remoteInputs.isNotEmpty()
        }
        main.post {
            OverlayService.instance?.showNotification(app, title, text, icon, pi, reply)
        }
    }
}
