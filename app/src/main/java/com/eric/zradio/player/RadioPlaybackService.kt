package com.eric.zradio.player

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.eric.zradio.R
import com.eric.zradio.ZRadioApp
import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.replay.ReplayPlaybackStatus
import com.eric.zradio.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * Standard AndroidX Media3 MediaSessionService.
 *
 * Provides native Android 14~16 foreground media playback compliance, lockscreen media card,
 * Bluetooth AVRCP metadata, and car steering-wheel next/previous station switching via
 * ForwardingPlayer command advertisement.
 */
@OptIn(UnstableApi::class)
class RadioPlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sessionActivity: PendingIntent? = null
    private var livePlayer: ForwardingPlayer? = null

    private fun wrapPlayer(engine: RadioEngine, basePlayer: Player): ForwardingPlayer =
        object : ForwardingPlayer(basePlayer) {
            override fun getAvailableCommands(): Player.Commands =
                super.getAvailableCommands().buildUpon()
                    .add(COMMAND_SEEK_TO_NEXT)
                    .add(COMMAND_SEEK_TO_PREVIOUS)
                    .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()

            override fun isCommandAvailable(command: Int): Boolean = when (command) {
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> true
                else -> super.isCommandAvailable(command)
            }

            override fun hasNextMediaItem(): Boolean = true
            override fun hasPreviousMediaItem(): Boolean = true

            override fun seekToNext() {
                ProgramAlarms.noteManualAction()
                engine.nextStation()
            }

            override fun seekToNextMediaItem() {
                ProgramAlarms.noteManualAction()
                engine.nextStation()
            }

            override fun seekToPrevious() {
                ProgramAlarms.noteManualAction()
                engine.prevStation()
            }

            override fun seekToPreviousMediaItem() {
                ProgramAlarms.noteManualAction()
                engine.prevStation()
            }

            override fun play() {
                ProgramAlarms.noteManualAction()
                engine.resume()
            }

            override fun pause() {
                ProgramAlarms.noteManualAction()
                engine.pause()
            }
        }

    override fun onCreate() {
        super.onCreate()
        val engine = (application as ZRadioApp).engine
        val stationAwarePlayer = wrapPlayer(engine, engine.getOrCreatePlayer())
        livePlayer = stationAwarePlayer
        engine.onPlayerReplaced = { newPlayer ->
            val wrapped = wrapPlayer(engine, newPlayer)
            livePlayer = wrapped
            // 回放占用 MediaSession 时，直播引擎的缓冲设置变更不能把会话抢回去。
            if (!(application as ZRadioApp).replayController.state.value.isEngaged) {
                mediaSession?.setPlayer(wrapped)
            }
            DiagLogger.log("SERVICE", "MediaSession swapped to rebuilt ExoPlayer")
        }

        val openAppIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        sessionActivity = PendingIntent.getActivity(
            this,
            0,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notifProvider = DefaultMediaNotificationProvider.Builder(this)
            .setChannelId(CHANNEL_ID)
            .setChannelName(R.string.notif_channel_name)
            .build()
        notifProvider.setSmallIcon(R.drawable.ic_stat)
        setMediaNotificationProvider(notifProvider)

        mediaSession = MediaSession.Builder(this, stationAwarePlayer)
            .setId("zradio2_session")
            .setSessionActivity(checkNotNull(sessionActivity))
            .build()

        DiagLogger.log("SERVICE", "RadioPlaybackService created (Media3 MediaSessionService)")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_USE_REPLAY -> {
                useReplayPlayer()
                return START_NOT_STICKY
            }
            ACTION_USE_LIVE -> {
                useLivePlayer()
                return START_NOT_STICKY
            }
        }
        if (intent?.action != ACTION_PLAY_SCHEDULED) return super.onStartCommand(intent, flags, startId)
        val key = ProgramAlarms.takeServiceKey(intent)
        val app = application as ZRadioApp
        if (key == null) {
            if (!isPlaybackOngoing() && !app.engine.snapshot.value.isActive) stopSelfResult(startId)
            return START_NOT_STICKY
        }

        val needsNotification = !isPlaybackOngoing()
        if (needsNotification) {
            try {
                showScheduledStartup()
            } catch (e: RuntimeException) {
                DiagLogger.log("SCHEDULE", "cannot promote scheduled playback: ${e.message}")
                stopSelfResult(startId)
                return START_NOT_STICKY
            }
        }
        serviceScope.launch {
            try {
                val accepted = ProgramAlarms.playIfDue(app, key)
                if (accepted) {
                    mediaSession?.let(::addSession)
                    if (needsNotification) delay(5_000)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                DiagLogger.log("SCHEDULE", "scheduled playback failed $key: ${e.message}")
            } finally {
                if (needsNotification && !isPlaybackOngoing() && !app.engine.snapshot.value.isActive) {
                    if (stopSelfResult(startId)) ServiceCompat.stopForeground(this@RadioPlaybackService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun showScheduledStartup() {
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel_name), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.schedule_starting))
            .setSmallIcon(R.drawable.ic_stat)
            .setContentIntent(sessionActivity)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()
        ServiceCompat.startForeground(
            this,
            DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    /** 把同一个 MediaSession 切到 app 级回放播放器；通知渠道/锁屏卡仍由 Media3 自动管理。 */
    private fun useReplayPlayer() {
        val app = application as ZRadioApp
        val p = app.replayController.sessionPlayerOrNull() ?: return
        mediaSession?.setPlayer(p)
        mediaSession?.let(::addSession)
        DiagLogger.log("SERVICE", "MediaSession -> replay player")
    }

    private fun useLivePlayer() {
        val p = livePlayer ?: return
        if (mediaSession?.player !== p) {
            mediaSession?.setPlayer(p)
            DiagLogger.log("SERVICE", "MediaSession -> live player")
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val app = application as ZRadioApp
        val replayActive = app.replayController.state.value.isEngaged
        if (!app.engine.snapshot.value.isActive && !replayActive) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        (application as? ZRadioApp)?.engine?.onPlayerReplaced = null
        serviceScope.cancel()
        mediaSession?.release()
        mediaSession = null
        DiagLogger.log("SERVICE", "RadioPlaybackService destroyed")
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL_ID = "zradio2_media_playback"
        const val ACTION_PLAY_SCHEDULED = "com.eric.zradio.action.PLAY_SCHEDULED"
        const val ACTION_USE_REPLAY = "com.eric.zradio.action.USE_REPLAY_PLAYER"
        const val ACTION_USE_LIVE = "com.eric.zradio.action.USE_LIVE_PLAYER"

        fun requestReplayPlayer(context: Context) {
            runCatching { context.startService(Intent(context, RadioPlaybackService::class.java).setAction(ACTION_USE_REPLAY)) }
        }

        fun requestLivePlayer(context: Context) {
            runCatching { context.startService(Intent(context, RadioPlaybackService::class.java).setAction(ACTION_USE_LIVE)) }
        }
    }
}
