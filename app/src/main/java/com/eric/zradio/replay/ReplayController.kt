package com.eric.zradio.replay

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import com.eric.zradio.player.RadioPlaybackService

/**
 * 回放专用的小型 Media3 播放器：只负责点播（HLS / 渐进式 M4A），不复用直播的换线与响度管线。
 * 它是 app 级单例，播放时由 RadioPlaybackService 的同一个 MediaSession 接管，锁屏/通知栏/蓝牙键走原有媒体会话。
 */
@androidx.annotation.OptIn(UnstableApi::class)
class ReplayController(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val progressStore = ReplayProgressStore(appContext)
    private var player: ExoPlayer? = null
    private var current: ReplayEpisode? = null
    private var ticker: Job? = null
    private var lastProgressSaveAtMs = 0L
    private var sleepEndAtMs = 0L
    private var sleepJob: Job? = null
    private var episodeQueue: List<ReplayEpisode> = emptyList()
    private var sessionPlayer: ForwardingPlayer? = null
    private var scheduleConflictText: String? = null

    private val _state = MutableStateFlow(ReplayPlaybackState())
    val state: StateFlow<ReplayPlaybackState> = _state.asStateFlow()

    /** stop() 时通知外部（例如取消正在后台解析的蜻蜓播放请求）。 */
    var onStopped: (() -> Unit)? = null

    /** 播放器报错（源站 403、URL 失效等）时通知 ViewModel 尝试另一个来源。 */
    var onPlaybackError: ((ReplayEpisode) -> Unit)? = null

    /** 队列切换（自动下一段、上一段/下一段、锁屏媒体键）都交回 ViewModel，走蜻蜓重签等播放前处理。 */
    var onEpisodeRequested: ((ReplayEpisode) -> Unit)? = null

    /** 交给 RadioPlaybackService 挂到 MediaSession 的播放器（与直播引擎互斥使用）。 */
    fun playerOrNull(): ExoPlayer? = player

    /** 给 MediaSession 用的转发层：暴露上一段/下一段命令，并把命令转回 ViewModel。 */
    fun sessionPlayerOrNull(): Player? {
        val p = player ?: return null
        sessionPlayer?.let { return it }
        val wrapped = object : ForwardingPlayer(p) {
            override fun getAvailableCommands(): Player.Commands =
                super.getAvailableCommands().buildUpon().apply {
                    if (hasNextEpisode()) {
                        add(COMMAND_SEEK_TO_NEXT)
                        add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    }
                    if (hasPreviousEpisode()) {
                        add(COMMAND_SEEK_TO_PREVIOUS)
                        add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    }
                }.build()

            override fun isCommandAvailable(command: Int): Boolean = when (command) {
                COMMAND_SEEK_TO_NEXT, COMMAND_SEEK_TO_NEXT_MEDIA_ITEM -> hasNextEpisode()
                COMMAND_SEEK_TO_PREVIOUS, COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM -> hasPreviousEpisode()
                else -> super.isCommandAvailable(command)
            }

            override fun hasNextMediaItem(): Boolean = hasNextEpisode()
            override fun hasPreviousMediaItem(): Boolean = hasPreviousEpisode()
            override fun seekToNext() { skipToNextEpisode() }
            override fun seekToNextMediaItem() { skipToNextEpisode() }
            override fun seekToPrevious() { skipToPreviousEpisode() }
            override fun seekToPreviousMediaItem() { skipToPreviousEpisode() }
        }
        sessionPlayer = wrapped
        return wrapped
    }

    fun setQueue(episodes: List<ReplayEpisode>) {
        episodeQueue = episodes
        val ep = current ?: return
        val hasNext = ReplayQueue.next(episodeQueue, ep) != null
        val hasPrevious = ReplayQueue.previous(episodeQueue, ep) != null
        _state.update {
            if (it.episodeKey == ep.key) it.copy(hasNextEpisode = hasNext, hasPreviousEpisode = hasPrevious) else it
        }
    }

    fun hasNextEpisode(): Boolean = current?.let { ReplayQueue.next(episodeQueue, it) != null } == true
    fun hasPreviousEpisode(): Boolean = current?.let { ReplayQueue.previous(episodeQueue, it) != null } == true

    fun skipToNextEpisode(): Boolean {
        val ep = current ?: return false
        val next = ReplayQueue.next(episodeQueue, ep) ?: return false
        val requested = onEpisodeRequested ?: return false
        requested(next)
        return true
    }

    fun skipToPreviousEpisode(): Boolean {
        val ep = current ?: return false
        val prev = ReplayQueue.previous(episodeQueue, ep) ?: return false
        val requested = onEpisodeRequested ?: return false
        requested(prev)
        return true
    }

    fun setScheduleConflict(text: String?) {
        scheduleConflictText = text
        _state.update { if (it.scheduleConflictText == text) it else it.copy(scheduleConflictText = text) }
    }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) { sync() }
        override fun onIsPlayingChanged(isPlaying: Boolean) { sync() }
        override fun onPlayerError(error: PlaybackException) {
            val ep = current ?: return
            ticker?.cancel()
            rememberProgress(ep)
            _state.update {
                if (it.episodeKey == ep.key) it.copy(status = ReplayPlaybackStatus.ERROR, error = friendlyError(error)) else it
            }
            clearSleepTimer()
            onPlaybackError?.invoke(ep)
        }
    }

    private fun ensurePlayer(): ExoPlayer {
        player?.let { return it }
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
            .build()
        // 蜻蜓FM 的签名入口会 302 到 http CDN；Media3 默认拒绝 https→http 跨协议跳转，必须显式放行。
        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(20_000)
            .setUserAgent("Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36")
        val mediaFactory = DefaultMediaSourceFactory(appContext).setDataSourceFactory(httpFactory)
        val created = ExoPlayer.Builder(appContext)
            .setMediaSourceFactory(mediaFactory)
            .setAudioAttributes(attrs, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        created.addListener(listener)
        player = created
        return created
    }

    fun play(episode: ReplayEpisode, stationName: String) {
        val p = ensurePlayer()
        current?.takeIf { it.key != episode.key }?.let { rememberProgress(it) }
        val savedResume = progressStore.load(episode.key, episode.durationMs)
        val startAt = savedResume ?: 0L
        current = episode
        _state.value = ReplayPlaybackState(
            episodeKey = episode.key,
            title = episode.title,
            stationName = stationName,
            dayLabel = episode.dayLabel,
            timeLabel = episode.timeLabel,
            platform = episode.platform,
            status = ReplayPlaybackStatus.BUFFERING,
            positionMs = startAt,
            durationMs = episode.durationMs,
            resumedFromMs = savedResume,
            sleepRemainingSec = currentSleepRemainingSec(),
            hasPreviousEpisode = ReplayQueue.previous(episodeQueue, episode) != null,
            hasNextEpisode = ReplayQueue.next(episodeQueue, episode) != null,
            scheduleConflictText = scheduleConflictText
        )
        lastProgressSaveAtMs = 0L
        val item = MediaItem.Builder()
            .setMediaId(episode.key)
            .setUri(episode.audioUrl)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("回放 · ${episode.title}")
                    .setArtist("${stationName} · ${episode.dayLabel} ${episode.timeLabel}")
                    .setSubtitle("回放 · ${episode.dayLabel} ${episode.timeLabel}")
                    .build()
            )
            .build()
        p.setMediaItem(item)
        if (startAt > 0L) p.seekTo(startAt)
        p.prepare()
        p.playWhenReady = true
        RadioPlaybackService.requestReplayPlayer(appContext)
        startTicker()
    }

    /** 在后台重新解析蜻蜓 URL 期间先给出「回放缓冲中」反馈，避免点击后看起来没反应。 */
    fun markBuffering(episode: ReplayEpisode, stationName: String) {
        current?.takeIf { it.key != episode.key }?.let { rememberProgress(it) }
        _state.value = ReplayPlaybackState(
            episodeKey = episode.key,
            title = episode.title,
            stationName = stationName,
            dayLabel = episode.dayLabel,
            timeLabel = episode.timeLabel,
            platform = episode.platform,
            status = ReplayPlaybackStatus.BUFFERING,
            positionMs = 0L,
            durationMs = episode.durationMs,
            sleepRemainingSec = currentSleepRemainingSec(),
            hasPreviousEpisode = ReplayQueue.previous(episodeQueue, episode) != null,
            hasNextEpisode = ReplayQueue.next(episodeQueue, episode) != null,
            scheduleConflictText = scheduleConflictText
        )
    }

    fun toggle() {
        val p = player ?: return
        val ep = current ?: return
        when (_state.value.status) {
            ReplayPlaybackStatus.PLAYING, ReplayPlaybackStatus.BUFFERING -> pause()
            ReplayPlaybackStatus.PAUSED -> {
                _state.update { it.copy(status = ReplayPlaybackStatus.BUFFERING, error = null) }
                p.playWhenReady = true
                startTicker()
            }
            ReplayPlaybackStatus.ENDED -> {
                p.seekTo(0L)
                _state.update { it.copy(status = ReplayPlaybackStatus.BUFFERING, positionMs = 0L, error = null, resumedFromMs = null) }
                p.playWhenReady = true
                startTicker()
            }
            ReplayPlaybackStatus.ERROR, ReplayPlaybackStatus.IDLE -> play(ep, _state.value.stationName)
        }
    }

    fun pause() {
        val p = player ?: return
        if (current == null) return
        p.playWhenReady = false
        ticker?.cancel()
        sync()
    }

    fun seekTo(positionMs: Long) {
        val p = player ?: return
        val ep = current ?: return
        val duration = _state.value.durationMs
        val target = if (duration > 0L) positionMs.coerceIn(0L, duration) else positionMs.coerceAtLeast(0L)
        p.seekTo(target)
        _state.update {
            val nextStatus = if (it.status == ReplayPlaybackStatus.ENDED) ReplayPlaybackStatus.PAUSED else it.status
            it.copy(positionMs = target, status = nextStatus)
        }
        rememberProgress(ep, target)
    }

    /** 快退/快进固定步长；边界夹在 [0, duration]。 */
    fun skipBy(deltaMs: Long) {
        val p = player ?: return
        val ep = current ?: return
        val duration = _state.value.durationMs.takeIf { it > 0L } ?: ep.durationMs
        val base = p.currentPosition.takeIf { it >= 0L } ?: _state.value.positionMs
        val target = (base + deltaMs).coerceIn(0L, duration.coerceAtLeast(0L))
        p.seekTo(target)
        _state.update {
            if (it.episodeKey != ep.key) it
            else it.copy(positionMs = target, status = if (it.status == ReplayPlaybackStatus.ENDED) ReplayPlaybackStatus.PAUSED else it.status)
        }
        rememberProgress(ep, target)
    }

    /** 设置回放定时关闭：到点前 5 秒线性淡出，到点暂停；<=0 取消。 */
    fun setSleepTimerMinutes(minutes: Int) {
        sleepEndAtMs = ReplaySleepTimer.endAt(System.currentTimeMillis(), minutes)
        sleepJob?.cancel()
        sleepJob = null
        player?.volume = 1f
        val remain = if (minutes <= 0) 0L else minutes * 60L
        _state.update { if (it.sleepRemainingSec == remain) it else it.copy(sleepRemainingSec = remain) }
        if (minutes > 0) startSleepTicker()
    }

    private fun currentSleepRemainingSec(): Long {
        return ReplaySleepTimer.remainingSec(sleepEndAtMs, System.currentTimeMillis())
    }

    private fun startSleepTicker() {
        sleepJob?.cancel()
        sleepJob = scope.launch {
            while (isActive) {
                if (sleepEndAtMs <= 0L) break
                val now = System.currentTimeMillis()
                if (ReplaySleepTimer.isExpired(sleepEndAtMs, now)) {
                    sleepEndAtMs = 0L
                    player?.volume = 1f
                    _state.update { it.copy(sleepRemainingSec = 0L) }
                    pause()
                    sleepJob = null
                    break
                }
                val remain = ReplaySleepTimer.remainingSec(sleepEndAtMs, now)
                ReplaySleepTimer.fadeVolume(sleepEndAtMs, now)?.let { player?.volume = it }
                _state.update { if (it.sleepRemainingSec == remain) it else it.copy(sleepRemainingSec = remain) }
                delay(250L)
            }
        }
    }

    private fun clearSleepTimer() {
        sleepEndAtMs = 0L
        sleepJob?.cancel()
        sleepJob = null
        player?.volume = 1f
        _state.update { if (it.sleepRemainingSec == 0L) it else it.copy(sleepRemainingSec = 0L) }
    }

    fun stop() {
        ticker?.cancel()
        ticker = null
        clearSleepTimer()
        current?.let { rememberProgress(it) }
        val p = player
        current = null
        episodeQueue = emptyList()
        scheduleConflictText = null
        runCatching {
            p?.stop()
            p?.clearMediaItems()
        }
        _state.value = ReplayPlaybackState()
        RadioPlaybackService.requestLivePlayer(appContext)
        onStopped?.invoke()
    }

    fun release() {
        ticker?.cancel()
        ticker = null
        clearSleepTimer()
        current = null
        runCatching {
            player?.removeListener(listener)
            player?.release()
        }
        player = null
        sessionPlayer = null
        scope.cancel()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (isActive) {
                refreshProgress()
                delay(500L)
            }
        }
    }

    private fun refreshProgress() {
        val p = player ?: return
        val ep = current ?: return
        val status = _state.value.status
        if (status != ReplayPlaybackStatus.PLAYING && status != ReplayPlaybackStatus.BUFFERING) return
        val reported = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: ep.durationMs
        val pos = p.currentPosition.coerceAtLeast(0L)
        _state.update {
            if (it.episodeKey != ep.key) it
            else it.copy(positionMs = if (reported > 0L) pos.coerceAtMost(reported) else pos, durationMs = reported)
        }
        val now = System.currentTimeMillis()
        if (now - lastProgressSaveAtMs >= PROGRESS_SAVE_INTERVAL_MS) {
            lastProgressSaveAtMs = now
            rememberProgress(ep, pos)
        }
    }

    private fun sync() {
        val p = player ?: return
        val ep = current ?: return
        val old = _state.value
        if (old.episodeKey != ep.key) return
        if (p.playbackState == Player.STATE_IDLE) {
            // onPlayerError 之后 Media3 会回到 IDLE，不要用 IDLE 覆盖已展示的错误。
            if (old.status == ReplayPlaybackStatus.ERROR) return
            return
        }
        val status = when {
            p.playbackState == Player.STATE_ENDED -> ReplayPlaybackStatus.ENDED
            !p.playWhenReady -> ReplayPlaybackStatus.PAUSED
            p.playbackState == Player.STATE_BUFFERING -> ReplayPlaybackStatus.BUFFERING
            p.isPlaying -> ReplayPlaybackStatus.PLAYING
            else -> ReplayPlaybackStatus.PAUSED
        }
        val reported = p.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: ep.durationMs
        val pos = p.currentPosition.coerceAtLeast(0L)
        val wasEnded = old.status == ReplayPlaybackStatus.ENDED
        _state.update {
            it.copy(
                status = status,
                positionMs = if (reported > 0L) pos.coerceAtMost(reported) else pos,
                durationMs = reported,
                error = if (status == ReplayPlaybackStatus.ERROR) it.error else null
            )
        }
        if (status == ReplayPlaybackStatus.PLAYING || status == ReplayPlaybackStatus.BUFFERING) startTicker()
        else if (status == ReplayPlaybackStatus.ENDED || status == ReplayPlaybackStatus.PAUSED) {
            ticker?.cancel()
            ticker = null
        }
        if (status == ReplayPlaybackStatus.ENDED) {
            progressStore.clear(ep.key)
            clearSleepTimer()
            if (!wasEnded) {
                val next = ReplayQueue.next(episodeQueue, ep)
                if (next != null) onEpisodeRequested?.invoke(next)
            }
        }
        else if (status == ReplayPlaybackStatus.PAUSED) rememberProgress(ep, pos)
    }

    private fun rememberProgress(ep: ReplayEpisode, fallbackPositionMs: Long = _state.value.positionMs) {
        val p = player
        val pos = (p?.currentPosition?.takeIf { it >= 0L } ?: fallbackPositionMs).coerceAtLeast(0L)
        val dur = _state.value.durationMs.takeIf { it > 0L } ?: ep.durationMs
        progressStore.save(ep.key, pos, dur)
    }

    private companion object {
        const val PROGRESS_SAVE_INTERVAL_MS = 5_000L
    }

    private fun friendlyError(error: PlaybackException): String {
        var cause: Throwable? = error.cause
        var code: Int? = null
        repeat(6) {
            val c = cause ?: return@repeat
            if (c is HttpDataSource.InvalidResponseCodeException) code = c.responseCode
            cause = c.cause
        }
        return when {
            code == 403 || code == 404 || code == 410 -> "源站未提供这段回放（HTTP $code）"
            error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "网络不可用，请检查连接"
            else -> "播放失败，这段回放可能已失效"
        }
    }
}
