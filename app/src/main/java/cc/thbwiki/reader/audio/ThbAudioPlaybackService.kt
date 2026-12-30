package cc.thbwiki.reader.audio

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import cc.thbwiki.reader.BuildConfig
import cc.thbwiki.reader.MainActivity
import cc.thbwiki.reader.R
import cc.thbwiki.reader.ui.components.InlineAudioController

/**
 * Foreground MediaPlaybackService that binds THBWiki's active MediaSession to a system
 * Notification.MediaStyle notification so Android / HyperOS Control Center, Lock Screen,
 * and Bluetooth/headset media controls display track metadata and control playback properly.
 */
class ThbAudioPlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_PLAY_PAUSE -> {
                promoteForegroundIfActive()
                InlineAudioController.toggleCurrentPlayPause()
            }
            ACTION_PREV -> {
                promoteForegroundIfActive()
                InlineAudioController.skipToPrevious()
            }
            ACTION_NEXT -> {
                promoteForegroundIfActive()
                InlineAudioController.skipToNext()
            }
            ACTION_STOP -> {
                InlineAudioController.stop()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }
        }
        updateNotification()
        return START_NOT_STICKY
    }

    /**
     * Android 17 (API 37) background audio hardening requires an active foreground service
     * before interacting with audio focus/playback from the background (e.g. tapping Play/Next
     * on a detached notification). Promote immediately before invoking [InlineAudioController].
     */
    private fun promoteForegroundIfActive() {
        val state = InlineAudioController.state.value
        val token = InlineAudioController.mediaSessionToken() ?: return
        if (state.activeUrl.isNullOrBlank()) return
        val notification = buildNotification(
            title = state.title.ifBlank { "THBWiki 音乐室" },
            subtitle = state.artist.ifBlank { "东方Project 原声音乐" },
            isPlaying = true,
            hasPlaylist = InlineAudioController.hasMultipleTracks(),
            token = token
        )
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        }
    }

    override fun onDestroy() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    private fun updateNotification() {
        val state = InlineAudioController.state.value
        val token = InlineAudioController.mediaSessionToken()
        if (state.activeUrl.isNullOrBlank() || token == null) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }

        val notification = buildNotification(
            title = state.title.ifBlank { "THBWiki 音乐室" },
            subtitle = state.artist.ifBlank { "东方Project 原声音乐" },
            isPlaying = state.isPlaying || state.isBuffering,
            hasPlaylist = InlineAudioController.hasMultipleTracks(),
            token = token
        )

        if (state.isPlaying || state.isBuffering) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            }.onFailure {
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
            }
        } else {
            runCatching {
                stopForeground(STOP_FOREGROUND_DETACH)
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
            }
        }
    }

    private fun buildNotification(
        title: String,
        subtitle: String,
        isPlaying: Boolean,
        hasPlaylist: Boolean,
        token: android.media.session.MediaSession.Token
    ): Notification {
        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPi = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPi = servicePendingIntent(ACTION_PREV, 1)
        val playPausePi = servicePendingIntent(ACTION_PLAY_PAUSE, 2)
        val nextPi = servicePendingIntent(ACTION_NEXT, 3)
        val stopPi = servicePendingIntent(ACTION_STOP, 4)

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(subtitle)
            .setContentIntent(contentPi)
            .setDeleteIntent(stopPi)
            .setOngoing(isPlaying)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)

        val compactIndices = if (hasPlaylist) {
            builder.addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    "上一首",
                    prevPi
                ).build()
            )
            builder.addAction(
                Notification.Action.Builder(
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (isPlaying) "暂停" else "播放",
                    playPausePi
                ).build()
            )
            builder.addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_next,
                    "下一首",
                    nextPi
                ).build()
            )
            intArrayOf(0, 1, 2)
        } else {
            builder.addAction(
                Notification.Action.Builder(
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (isPlaying) "暂停" else "播放",
                    playPausePi
                ).build()
            )
            builder.addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_menu_close_clear_cancel,
                    "停止",
                    stopPi
                ).build()
            )
            intArrayOf(0, 1)
        }

        val mediaStyle = Notification.MediaStyle()
            .setMediaSession(token)
            .setShowActionsInCompactView(*compactIndices)
        builder.style = mediaStyle
        return builder.build()
    }

    private fun servicePendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(this, ThbAudioPlaybackService::class.java).setAction(action)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        return if (action != ACTION_STOP && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            PendingIntent.getForegroundService(this, requestCode, intent, flags)
        } else {
            PendingIntent.getService(this, requestCode, intent, flags)
        }
    }
    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "音频播放控制",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "在系统通知栏与控制中心显示正在播放的曲目"
                setShowBadge(false)
                setSound(null, null)
            }
            nm.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "thbwiki_audio_playback"
        private const val NOTIFICATION_ID = 1042

        const val ACTION_SYNC = "${BuildConfig.APPLICATION_ID}.audio.SYNC"
        const val ACTION_PLAY_PAUSE = "${BuildConfig.APPLICATION_ID}.audio.PLAY_PAUSE"
        const val ACTION_PREV = "${BuildConfig.APPLICATION_ID}.audio.PREV"
        const val ACTION_NEXT = "${BuildConfig.APPLICATION_ID}.audio.NEXT"
        const val ACTION_STOP = "${BuildConfig.APPLICATION_ID}.audio.STOP"

        fun sync(context: Context, isPlayingOrBuffering: Boolean) {
            val intent = Intent(context, ThbAudioPlaybackService::class.java).setAction(ACTION_SYNC)
            runCatching {
                if (isPlayingOrBuffering && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, ThbAudioPlaybackService::class.java))
            }
        }
    }
}
