package com.eric.zradio.player

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.upstream.DefaultAllocator
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.eric.zradio.data.UserPreferences
import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.model.PlaybackSnapshot
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.Station
import com.eric.zradio.model.StreamLine
import com.eric.zradio.model.StreamProtocol
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * ZRadio 2.0 zero-dropout playback engine built on AndroidX Media3 + OkHttp 5.
 *
 * Key architectural guarantees vs v1.13.6:
 * 1. NO mid-playback seekBack (`maybeReserveLiveCushion` deleted) — HLS uses Media3 native
 *    LiveConfiguration speed control so playback never gets kicked behind the live window.
 * 2. Progressive MP3/AAC streams use LiveProgressiveDataSource + LiveRangeStripInterceptor
 *    (zero bogus Range headers on reconnect), readTimeout=12s (above Qingting ELB burst gaps),
 *    and rebuffer threshold capped <= 3s so progressive streams never deadlock.
 * 3. Concurrent multi-cluster LineRacer picks fastest healthy CDN route at startup;
 *    ClusterCircuitBreaker trips failing clusters for 15 min and routes around ELB aliases.
 * 4. Standard MediaSessionService integration keeps Android 14~16, lockscreen, Bluetooth AVRCP,
 *    and car steering-wheel controls natively synchronized.
 */
@OptIn(UnstableApi::class)
class RadioEngine(
    private val context: Context,
    private val prefs: UserPreferences
) {
    private val appCtx = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val circuitBreaker = ClusterCircuitBreaker()
    val loudnessProcessor = LoudnessProcessor()
    private val transferStats = LiveProgressiveDataSource.TransferStats()

    val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectionPool(ConnectionPool(6, 45, TimeUnit.SECONDS))
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .addNetworkInterceptor(LiveRangeStripInterceptor())
        .build()

    private val lineRacer = LineRacer(okHttpClient, circuitBreaker)

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    // Emits the TARGET stationId of sequential next/prev steps (steering wheel, media keys, transport prev/next).
    // Uses the synchronously advanced queue target (not the async line-probing _snapshot), so rapid presses
    // always land on the exact Nth station. Direct station taps via playStation() never emit here.
    private val _sequentialSkipFlow = MutableSharedFlow<Int>(
        extraBufferCapacity = 32,
        onBufferOverflow = BufferOverflow.DROP_OLDEST
    )
    val sequentialSkipFlow: SharedFlow<Int> = _sequentialSkipFlow.asSharedFlow()

    @Volatile var carModeActive: Boolean = false
        private set
    @Volatile var largeAudioBufferActive: Boolean = true
        private set

    var onPlayerReplaced: ((ExoPlayer) -> Unit)? = null

    private var exoPlayer: ExoPlayer? = null
    private var playerBuiltWithLargeAudioBuffer: Boolean = true
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var queue: List<Station> = emptyList()
    private var currentStation: Station? = null
    private var currentLineIndex: Int = 0
    private var currentLine: StreamLine? = null
    private val triedLineIndices = LinkedHashSet<Int>()

    private var userPaused = false
    private var linePlayedCleanly = false
    private var playingStartedAtMs = 0L
    private var listenedAccumMs = 0L
    private var listenAnchorMs = 0L
    private var lastGainPersistMs = 0L
    private var lastHeartbeatMs = 0L
    private var bufferingEnteredAtMs = 0L
    private var pausedAtElapsedMs = 0L
    private var reconnectAttempt = 0

    private val engineCreatedAtElapsedMs = SystemClock.elapsedRealtime()
    @Volatile private var wakeGuardUntilElapsedMs = engineCreatedAtElapsedMs + PlaybackBufferPolicy.COLD_START_GUARD_MS
    private var lastClockElapsedMs = engineCreatedAtElapsedMs
    private var lastClockUptimeMs = SystemClock.uptimeMillis()
    private var pendingWakeResetOnResume = false
    private var pendingSoftFadeIn = false

    private var sleepEndAtMs = 0L
    private var raceJob: Job? = null
    private var reconnectJob: Job? = null
    private var tickerJob: Job? = null
    private var noticeClearJob: Job? = null
    private var fadeInJob: Job? = null

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var screenWakeReceiver: BroadcastReceiver? = null
    @Volatile private var lastNetwork: Network? = null

    init {
        registerNetworkCallback()
        registerScreenWakeReceiver()
    }

    private fun isInColdOrWakeGuard(nowElapsedMs: Long = SystemClock.elapsedRealtime()): Boolean =
        nowElapsedMs < wakeGuardUntilElapsedMs

    private inner class AdaptiveLiveLoadControl : DefaultLoadControl(
        DefaultAllocator(true, C.DEFAULT_BUFFER_SEGMENT_SIZE),
        /* minBufferMs = */ 30_000,
        /* maxBufferMs = */ 90_000,
        /* bufferForPlaybackMs = */ 1_800,
        /* bufferForPlaybackAfterRebufferMs = */ 2_400,
        /* targetBufferBytes = */ DEFAULT_TARGET_BUFFER_BYTES,
        /* prioritizeTimeOverSizeThresholds = */ DEFAULT_PRIORITIZE_TIME_OVER_SIZE_THRESHOLDS,
        /* backBufferDurationMs = */ 20_000,
        /* retainBackBufferFromKeyframe = */ false
    ) {
        override fun shouldStartPlayback(parameters: LoadControl.Parameters): Boolean {
            val requiredMs = PlaybackBufferPolicy.requiredStartBufferMs(
                carMode = carModeActive,
                largeAudioBuffer = largeAudioBufferActive,
                coldOrWakeGuard = isInColdOrWakeGuard(),
                rebuffering = parameters.rebuffering
            )
            val requiredUs = PlaybackBufferPolicy.effectiveStartBufferUs(requiredMs, parameters.targetLiveOffsetUs)
            val speed = parameters.playbackSpeed.takeIf { it > 0f } ?: 1f
            val playoutBufferedUs = Util.getPlayoutDurationForMediaDuration(parameters.bufferedDurationUs, speed)
            if (requiredUs > 0L && playoutBufferedUs < requiredUs) return false
            return super.shouldStartPlayback(parameters)
        }
    }

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val loadControl = AdaptiveLiveLoadControl()
        val useLargeAudioBuffer = largeAudioBufferActive
        val profile = PlaybackBufferPolicy.audioTrackProfile(useLargeAudioBuffer)
        val bufferSizeProvider = DefaultAudioTrackBufferSizeProvider.Builder()
            .setMinPcmBufferDurationUs(profile.minPcmBufferDurationUs)
            .setMaxPcmBufferDurationUs(profile.maxPcmBufferDurationUs)
            .setPcmBufferMultiplicationFactor(profile.pcmBufferMultiplicationFactor)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(appCtx) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(loudnessProcessor))
                    .setAudioTrackBufferSizeProvider(bufferSizeProvider)
                    .build()
            }
        }.setEnableDecoderFallback(true)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(appCtx, renderersFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttrs, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(playerListener)
        player.addAnalyticsListener(analyticsListener)
        exoPlayer = player
        playerBuiltWithLargeAudioBuffer = useLargeAudioBuffer
        ensureMetricsTicker()
        DiagLogger.log(
            "ENGINE",
            "ExoPlayer Media3 initialized (carMode=$carModeActive, largeAudioBuf=$useLargeAudioBuffer[${profile.minPcmBufferDurationUs / 1000}..${profile.maxPcmBufferDurationUs / 1000}ms], readTimeout=12s)"
        )
        return player
    }

    private fun rebuildPlayerForAudioBuffer() {
        val old = exoPlayer ?: return
        val wasActive = !userPaused && currentStation != null && _snapshot.value.isActive
        val resumeStation = currentStation
        val resumeLineIdx = currentLineIndex
        fadeInJob?.cancel()
        old.removeListener(playerListener)
        old.removeAnalyticsListener(analyticsListener)
        exoPlayer = null

        val replacement = getOrCreatePlayer()
        onPlayerReplaced?.invoke(replacement)
        runCatching {
            old.stop()
            old.release()
        }
        DiagLogger.log("ENGINE", "rebuilt ExoPlayer for largeAudioBuf=$largeAudioBufferActive (wasActive=$wasActive)")
        if (wasActive && resumeStation != null) {
            playStation(resumeStation, forcedLineIndex = resumeLineIdx.takeIf { it in resumeStation.lines.indices })
        }
    }

    fun attachMediaSessionService() {
        if (controllerFuture != null) return
        runCatching {
            val token = SessionToken(appCtx, ComponentName(appCtx, RadioPlaybackService::class.java))
            controllerFuture = MediaController.Builder(appCtx, token).buildAsync()
        }.onFailure {
            DiagLogger.log("SERVICE", "attachMediaSessionService failed: ${it.message}")
        }
    }

    fun setQueue(stations: List<Station>) {
        queue = stations
    }

    fun hasSelectedStation(): Boolean = currentStation != null

    fun applySettings(
        dynEq: Boolean,
        offsetDb: Float,
        carMode: Boolean,
        largeAudioBuffer: Boolean = largeAudioBufferActive
    ) {
        loudnessProcessor.enabled = dynEq
        loudnessProcessor.offsetDb = offsetDb
        carModeActive = carMode
        largeAudioBufferActive = largeAudioBuffer
        if (exoPlayer != null && playerBuiltWithLargeAudioBuffer != largeAudioBuffer) {
            rebuildPlayerForAudioBuffer()
        }
    }

    fun playStation(station: Station, forcedLineIndex: Int? = null) {
        if (station.lines.isEmpty()) return
        // 选直播电台 = 退出回放：先停回放并把同一个 MediaSession 还给直播 Player。
        (appCtx as? com.eric.zradio.ZRadioApp)?.replayController?.let { if (it.state.value.isEngaged) it.stop() }
        RadioPlaybackService.requestLivePlayer(appCtx)
        checkAndHandleSleepWake("play")
        attachMediaSessionService()
        userPaused = false
        pausedAtElapsedMs = 0L
        pendingWakeResetOnResume = false
        reconnectAttempt = 0
        reconnectJob?.cancel()
        raceJob?.cancel()
        fadeInJob?.cancel()

        val stationChanged = currentStation?.id != station.id
        if (stationChanged) {
            listenedAccumMs = 0L
            listenAnchorMs = 0L
        }
        currentStation = station
        triedLineIndices.clear()

        scope.launch {
            prefs.pushHistory(station.id)
            val storedGain = prefs.getStoredGainDb(station.id)
            if (storedGain != null) {
                loudnessProcessor.pendingSeedDb = storedGain
                loudnessProcessor.seedGainDb(storedGain)
            } else {
                loudnessProcessor.pendingSeedDb = Float.NaN
            }
        }

        raceJob = scope.launch {
            if (forcedLineIndex == null && station.lines.size > 1) {
                dispatch(PlaybackEvent.StartProbing(station, station.lines.size.coerceAtMost(3)))
            }
            val result = lineRacer.selectBestLine(station.lines, forcedLineIndex)
            if (currentStation?.id != station.id || userPaused) return@launch
            startLine(station, result.lineIndex, result.latencyMs)
        }
    }

    fun selectLine(lineIndex: Int) {
        val st = currentStation ?: return
        if (lineIndex !in st.lines.indices) return
        playStation(st, forcedLineIndex = lineIndex)
    }

    fun togglePlayPause() {
        val st = currentStation
        if (st == null) {
            queue.firstOrNull()?.let { playStation(it) }
            return
        }
        if (_snapshot.value.isActive) {
            pause()
        } else {
            resume()
        }
    }

    fun pause() {
        userPaused = true
        pausedAtElapsedMs = SystemClock.elapsedRealtime()
        raceJob?.cancel()
        reconnectJob?.cancel()
        fadeInJob?.cancel()
        pendingSoftFadeIn = false
        pauseListenClock()
        exoPlayer?.apply {
            volume = 1f
            playWhenReady = false
        }
        dispatch(PlaybackEvent.UserPaused)
        DiagLogger.log("CTRL", "user pause")
    }

    fun resume() {
        val st = currentStation ?: return
        val sleepDelta = checkAndHandleSleepWake("resume")
        val nowElapsed = SystemClock.elapsedRealtime()
        val resetReason = PlaybackBufferPolicy.evaluateResumeReset(
            pausedElapsedMs = pausedAtElapsedMs,
            nowElapsedMs = nowElapsed,
            deepSleepDeltaMs = sleepDelta,
            pendingWakeReset = pendingWakeResetOnResume
        )
        attachMediaSessionService()
        userPaused = false
        pausedAtElapsedMs = 0L
        pendingWakeResetOnResume = false
        reconnectAttempt = 0
        reconnectJob?.cancel()
        fadeInJob?.cancel()
        val p = getOrCreatePlayer()
        val state = p.playbackState
        val needCleanReset = state == Player.STATE_IDLE || state == Player.STATE_ENDED ||
            currentLine == null || resetReason != PlaybackBufferPolicy.ResumeResetReason.NONE
        if (needCleanReset) {
            if (resetReason != PlaybackBufferPolicy.ResumeResetReason.NONE) {
                DiagLogger.log("CTRL", "resume reset ($resetReason, sleep=${sleepDelta}ms) -> clean live reconnect")
                p.stop()
                p.clearMediaItems()
                lineRacer.clearCache()
                scope.launch(Dispatchers.IO) {
                    runCatching { okHttpClient.connectionPool.evictAll() }
                }
            }
            playStation(st, forcedLineIndex = currentLineIndex.takeIf { it in st.lines.indices })
        } else {
            pendingSoftFadeIn = true
            if (!isSleepFadingNow()) p.volume = SOFT_FADE_START_VOL
            bufferingEnteredAtMs = nowElapsed
            transferStats.reset()
            p.playWhenReady = true
            p.play()
            if (p.isPlaying) {
                onEnteredPlaying(p.totalBufferedDuration.coerceAtLeast(0L))
            } else {
                dispatch(PlaybackEvent.PlayerBuffering(p.totalBufferedDuration.coerceAtLeast(0L)))
            }
        }
        DiagLogger.log("CTRL", "resume station=${st.name} reset=$resetReason")
    }

    fun nextStation() {
        if (queue.isEmpty()) return
        val cur = currentStation
        val idx = if (cur == null) -1 else queue.indexOfFirst { it.id == cur.id }
        val next = queue[(idx + 1).mod(queue.size)]
        playStation(next)
        _sequentialSkipFlow.tryEmit(next.id)
    }

    fun prevStation() {
        if (queue.isEmpty()) return
        val cur = currentStation
        val idx = if (cur == null) 0 else queue.indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
        val prev = queue[(idx - 1).mod(queue.size)]
        playStation(prev)
        _sequentialSkipFlow.tryEmit(prev.id)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepEndAtMs = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
        if (minutes > 0) ensureMetricsTicker()
        exoPlayer?.volume = 1f
        DiagLogger.log("SLEEP", if (minutes <= 0) "cancelled" else "armed for ${minutes}m")
    }

    fun stopAll() {
        userPaused = true
        pausedAtElapsedMs = SystemClock.elapsedRealtime()
        raceJob?.cancel()
        reconnectJob?.cancel()
        fadeInJob?.cancel()
        pendingSoftFadeIn = false
        pauseListenClock()
        exoPlayer?.stop()
        dispatch(PlaybackEvent.Stopped)
    }

    private fun startLine(station: Station, lineIdx: Int, latencyMs: Long?) {
        val line = station.lineAt(lineIdx) ?: return
        currentLineIndex = lineIdx
        currentLine = line
        triedLineIndices.add(lineIdx)
        linePlayedCleanly = false
        bufferingEnteredAtMs = SystemClock.elapsedRealtime()
        transferStats.reset()
        fadeInJob?.cancel()
        pendingSoftFadeIn = true

        dispatch(PlaybackEvent.StartBuffering(station, lineIdx, line, latencyMs))
        DiagLogger.log(
            "PLAY",
            "station=${station.name}(id=${station.id}) L${lineIdx + 1}/${station.lines.size} " +
                "[${line.protocol.badge}/${line.clusterId}] lat=${latencyMs ?: -1}ms guard=${isInColdOrWakeGuard()}"
        )

        val player = getOrCreatePlayer()
        if (!isSleepFadingNow()) {
            player.volume = SOFT_FADE_START_VOL
        }
        val mediaSource = buildMediaSource(station, line)
        player.setMediaSource(mediaSource)
        player.prepare()
        player.playWhenReady = true
    }

    private fun buildMediaSource(station: Station, line: StreamLine): MediaSource {
        val isHls = line.protocol == StreamProtocol.HLS
        val okFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent(LineRacer.USER_AGENT)
        val dsFactory = LiveProgressiveDataSource.Factory(
            delegateFactory = okFactory,
            progressiveLive = !isHls,
            stats = transferStats
        )
        val errPolicy = LiveErrorPolicy(isHls = isHls, carMode = carModeActive)

        val metadata = MediaMetadata.Builder()
            .setTitle(station.name)
            .setArtist(station.subtitle().ifBlank { station.region })
            .setAlbumTitle(station.group.ifBlank { "ZRadio" })
            .setStation(station.name)
            .build()

        val itemBuilder = MediaItem.Builder()
            .setUri(Uri.parse(line.url))
            .setMediaMetadata(metadata)

        if (isHls) {
            // Native Media3 live playback speed control: keep targetOffsetMs UNSET so HLS preserves
            // the playlist's natural 3x targetDuration (18~30s) live cushion!
            itemBuilder.setLiveConfiguration(
                MediaItem.LiveConfiguration.Builder()
                    .setMinPlaybackSpeed(0.97f)
                    .setMaxPlaybackSpeed(1.03f)
                    .build()
            )
            return HlsMediaSource.Factory(dsFactory)
                .setLoadErrorHandlingPolicy(errPolicy)
                .setAllowChunklessPreparation(true)
                .createMediaSource(itemBuilder.build())
        }

        return ProgressiveMediaSource.Factory(dsFactory)
            .setLoadErrorHandlingPolicy(errPolicy)
            .createMediaSource(itemBuilder.build())
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            val p = exoPlayer ?: return
            val bufMs = p.totalBufferedDuration.coerceAtLeast(0L)
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    if (bufferingEnteredAtMs == 0L) bufferingEnteredAtMs = SystemClock.elapsedRealtime()
                    if (!userPaused) dispatch(PlaybackEvent.PlayerBuffering(bufMs))
                }
                Player.STATE_READY -> {
                    bufferingEnteredAtMs = 0L
                    if (p.playWhenReady && !userPaused) {
                        onEnteredPlaying(bufMs)
                    } else {
                        dispatch(PlaybackEvent.SystemPaused)
                    }
                }
                Player.STATE_ENDED -> {
                    // Live radio should never end naturally: treat unexpected EOF as dropped stream
                    if (!userPaused && currentStation != null) {
                        DiagLogger.log("EOF", "unexpected stream end on L${currentLineIndex + 1} -> recover")
                        handleStreamFailure(reason = "unexpected_eof", immediateTrip = false)
                    }
                }
                Player.STATE_IDLE -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val p = exoPlayer ?: return
            if (isPlaying) {
                onEnteredPlaying(p.totalBufferedDuration.coerceAtLeast(0L))
            } else {
                pauseListenClock()
                if (!userPaused && p.playWhenReady && p.playbackState == Player.STATE_BUFFERING) {
                    dispatch(PlaybackEvent.PlayerBuffering(p.totalBufferedDuration.coerceAtLeast(0L)))
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            if (!playWhenReady && !userPaused && currentStation != null) {
                pauseListenClock()
                dispatch(PlaybackEvent.SystemPaused)
                DiagLogger.log("FOCUS", "playWhenReady=false reason=$reason")
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            if (userPaused || currentStation == null) return
            val p = exoPlayer
            // HLS fell behind sliding window (e.g. after long focus pause): silently snap to live edge!
            if (LiveErrorPolicy.isBehindLiveWindow(error) && p != null) {
                DiagLogger.log("HLS", "BehindLiveWindow -> seekToDefaultPosition()")
                p.seekToDefaultPosition()
                p.prepare()
                p.playWhenReady = true
                return
            }
            val fatal = LiveErrorPolicy.isFatalForQuickFailover(error)
            DiagLogger.log("ERR", "code=${error.errorCodeName} fatal=$fatal cause=${error.cause?.javaClass?.simpleName}")
            handleStreamFailure(
                reason = error.errorCodeName,
                immediateTrip = fatal || !linePlayedCleanly
            )
        }
    }

    private val analyticsListener = object : AnalyticsListener {
        override fun onAudioDecoderInitialized(
            eventTime: AnalyticsListener.EventTime,
            decoderName: String,
            initializedTimestampMs: Long,
            initializationDurationMs: Long
        ) {
            DiagLogger.log("CODEC", "$decoderName init=${initializationDurationMs}ms")
        }

        override fun onAudioInputFormatChanged(
            eventTime: AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?
        ) {
            val kbps = if (format.bitrate > 0) format.bitrate / 1000 else 0
            DiagLogger.log("FMT", "${format.sampleMimeType} ${format.channelCount}ch ${format.sampleRate}Hz ${kbps}kbps")
            if (kbps > 0) {
                _snapshot.update { it.copy(route = it.route.copy(bitrateKbps = kbps)) }
            }
        }

        override fun onLoadError(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
            error: IOException,
            wasCanceled: Boolean
        ) {
            DiagLogger.log("HTTP_ERR", "canceled=$wasCanceled ${error.javaClass.simpleName}")
        }
    }

    private fun onEnteredPlaying(bufMs: Long) {
        val now = SystemClock.elapsedRealtime()
        bufferingEnteredAtMs = 0L
        if (!linePlayedCleanly) {
            playingStartedAtMs = now
        }
        linePlayedCleanly = true
        reconnectAttempt = 0
        if (pendingSoftFadeIn) {
            pendingSoftFadeIn = false
            startSoftFadeIn()
        }
        resumeListenClock()
        dispatch(PlaybackEvent.PlayerReadyPlaying(bufMs))
        DiagLogger.log("PLAYING", "L${currentLineIndex + 1} buf=${bufMs}ms")
    }

    private fun isSleepFadingNow(): Boolean =
        sleepEndAtMs > 0L && (sleepEndAtMs - System.currentTimeMillis()) <= 5_000L

    private fun startSoftFadeIn() {
        fadeInJob?.cancel()
        val p = exoPlayer ?: return
        if (isSleepFadingNow()) return
        fadeInJob = scope.launch {
            val steps = 7
            val stepMs = 40L
            for (i in 1..steps) {
                if (userPaused || isSleepFadingNow() || exoPlayer !== p) return@launch
                val frac = i.toFloat() / steps.toFloat()
                p.volume = SOFT_FADE_START_VOL + (1f - SOFT_FADE_START_VOL) * frac
                if (i < steps) delay(stepMs)
            }
        }
    }

    private fun handleStreamFailure(reason: String, immediateTrip: Boolean) {
        val station = currentStation ?: return
        val line = currentLine
        if (line != null) {
            val tripped = circuitBreaker.recordFailure(line.clusterId, immediateTrip = immediateTrip)
            DiagLogger.log("FAIL", "cluster=${line.clusterId} tripped=$tripped reason=$reason")
        }

        // Evict stale sockets asynchronously
        scope.launch(Dispatchers.IO) {
            runCatching { okHttpClient.connectionPool.evictAll() }
        }

        val nextIdx = circuitBreaker.selectNextFailoverLine(
            lines = station.lines,
            currentLineIndex = currentLineIndex,
            triedIndices = triedLineIndices
        )

        if (nextIdx != null) {
            val nextLine = station.lines[nextIdx]
            val prevIdx = currentLineIndex
            dispatch(PlaybackEvent.Failover(prevIdx, nextIdx, nextLine, reason))
            scheduleClearNotice()
            DiagLogger.log("FAILOVER", "L${prevIdx + 1} -> L${nextIdx + 1} [${nextLine.protocol.badge}/${nextLine.clusterId}]")
            startLine(station, nextIdx, lineRacer.cachedLatency(nextLine.url))
            return
        }

        // All lines exhausted this sweep -> exponential backoff automatic reconnect
        scheduleReconnect(station)
    }

    private fun scheduleReconnect(station: Station) {
        reconnectJob?.cancel()
        reconnectAttempt++
        val delaysSec = intArrayOf(2, 4, 8, 15, 20)
        val waitSec = delaysSec[(reconnectAttempt - 1).coerceAtMost(delaysSec.lastIndex)]
        DiagLogger.log("RETRY", "all lines exhausted -> reconnect #$reconnectAttempt in ${waitSec}s")
        reconnectJob = scope.launch {
            for (rem in waitSec downTo 1) {
                if (userPaused || currentStation?.id != station.id) return@launch
                dispatch(PlaybackEvent.ScheduleReconnect(reconnectAttempt, rem))
                delay(1000L)
            }
            if (!userPaused && currentStation?.id == station.id) {
                triedLineIndices.clear()
                val winner = lineRacer.selectBestLine(station.lines, forcedIndex = null)
                if (!userPaused && currentStation?.id == station.id) {
                    startLine(station, winner.lineIndex, winner.latencyMs)
                }
            }
        }
    }

    private fun ensureMetricsTicker() {
        if (tickerJob?.isActive == true) return
        tickerJob = scope.launch {
            while (isActive) {
                val idle = userPaused && sleepEndAtMs == 0L && !_snapshot.value.isActive
                delay(if (idle) 1500L else 500L)
                val p = exoPlayer
                val nowElapsed = SystemClock.elapsedRealtime()
                val sleepDelta = checkAndHandleSleepWake("ticker")
                val sinceByteNow = System.currentTimeMillis() - transferStats.lastByteAtMs.get()
                if (p != null && currentStation != null && PlaybackBufferPolicy.shouldReconnectActiveOnWake(
                        deepSleepDeltaMs = sleepDelta,
                        playWhenReady = p.playWhenReady,
                        isPlaying = p.isPlaying,
                        userPaused = userPaused,
                        msSinceLastByte = sinceByteNow
                    )
                ) {
                    DiagLogger.log("WAKE", "stalled active playback after STR (${sleepDelta}ms, silence=${sinceByteNow}ms) -> clean reconnect")
                    p.stop()
                    p.clearMediaItems()
                    playStation(currentStation!!, forcedLineIndex = currentLineIndex.takeIf { it in currentStation!!.lines.indices })
                    continue
                }
                val bufMs = p?.totalBufferedDuration?.coerceAtLeast(0L) ?: 0L

                // Mark cluster healthy after 12s of sustained clean playback, and release cold/wake guard once stable
                if (linePlayedCleanly && playingStartedAtMs > 0L && nowElapsed - playingStartedAtMs >= 12_000L) {
                    currentLine?.let { circuitBreaker.recordSuccess(it.clusterId) }
                    playingStartedAtMs = 0L
                    if (nowElapsed >= wakeGuardUntilElapsedMs) {
                        wakeGuardUntilElapsedMs = 0L
                    }
                }

                // Persist learned loudness gain every 15s during active play
                val st = currentStation
                if (st != null && p?.isPlaying == true && loudnessProcessor.hasLearnedGain &&
                    nowElapsed - lastGainPersistMs >= 15_000L
                ) {
                    lastGainPersistMs = nowElapsed
                    val db = loudnessProcessor.learnedGainDb
                    if (db < -0.5f || db > 0.5f) {
                        launch(Dispatchers.IO) { prefs.storeGainDb(st.id, db) }
                    }
                }

                // Periodic playback heartbeat every 15s for transparent soak & real-device diagnostics
                if (st != null && p?.isPlaying == true && nowElapsed - lastHeartbeatMs >= 15_000L) {
                    lastHeartbeatMs = nowElapsed
                    DiagLogger.log(
                        "HEARTBEAT",
                        "station=${st.name}(id=${st.id}) L${currentLineIndex + 1}[${currentLine?.protocol?.badge}/${currentLine?.clusterId}] " +
                            "buf=${bufMs}ms listened=${currentListenedMs() / 1000L}s bytes=${transferStats.bytesReadTotal.get()}"
                    )
                }

                // Gentle passive stall safety net (ONLY when 0 bytes arrived for a long window):
                // Progressive >= 14s zero bytes (above 12s readTimeout); HLS >= 26s zero bytes.
                if (p != null && !userPaused && st != null &&
                    p.playbackState == Player.STATE_BUFFERING && bufferingEnteredAtMs > 0L
                ) {
                    val bufElapsed = nowElapsed - bufferingEnteredAtMs
                    val sinceByte = System.currentTimeMillis() - transferStats.lastByteAtMs.get()
                    val isHls = currentLine?.protocol == StreamProtocol.HLS
                    val zeroByteLimit = if (isHls) 26_000L else 14_000L
                    if (bufElapsed >= zeroByteLimit && sinceByte >= zeroByteLimit) {
                        bufferingEnteredAtMs = 0L
                        DiagLogger.log("STALL", "0 bytes for ${sinceByte}ms (isHls=$isHls) -> failover")
                        handleStreamFailure(reason = "zero_bytes_${sinceByte}ms", immediateTrip = false)
                    }
                }

                // Sleep timer with smooth 5-second linear volume fade-out
                var sleepRemSec = 0L
                if (sleepEndAtMs > 0L) {
                    val leftMs = sleepEndAtMs - System.currentTimeMillis()
                    if (leftMs <= 0L) {
                        sleepEndAtMs = 0L
                        ProgramAlarms.noteManualAction()
                        pause()
                        p?.volume = 1f
                        DiagLogger.log("SLEEP", "timer elapsed -> paused")
                    } else {
                        sleepRemSec = (leftMs + 999L) / 1000L
                        if (leftMs <= 5000L && p != null) {
                            fadeInJob?.cancel()
                            p.volume = (leftMs / 5000f).coerceIn(0.05f, 1f)
                        }
                    }
                }

                dispatch(
                    PlaybackEvent.MetricsTick(
                        bufferedMs = bufMs,
                        listenedSec = currentListenedMs() / 1000L,
                        sleepRemainingSec = sleepRemSec,
                        audioLevel = loudnessProcessor.currentLevel,
                        autoGainDb = loudnessProcessor.autoGainDb,
                        totalGainDb = loudnessProcessor.appliedGainDb
                    )
                )
            }
        }
    }

    private fun scheduleClearNotice() {
        noticeClearJob?.cancel()
        noticeClearJob = scope.launch {
            delay(5000L)
            dispatch(PlaybackEvent.ClearNotice)
        }
    }

    private fun registerNetworkCallback() {
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val switched = lastNetwork != null && lastNetwork != network
                lastNetwork = network
                if (switched) {
                    scope.launch(Dispatchers.IO) {
                        runCatching { okHttpClient.connectionPool.evictAll() }
                    }
                }
                mainHandler.post {
                    val st = currentStation ?: return@post
                    if (userPaused) return@post
                    val status = _snapshot.value.status
                    if (status is PlaybackStatus.Reconnecting || status is PlaybackStatus.Error) {
                        DiagLogger.log("NET", "network available (switched=$switched) -> fast recover")
                        reconnectAttempt = 0
                        triedLineIndices.clear()
                        playStation(st)
                    }
                }
            }

            override fun onLost(network: Network) {
                DiagLogger.log("NET", "network lost")
            }
        }
        runCatching {
            cm.registerDefaultNetworkCallback(cb)
            networkCallback = cb
        }
    }

    private fun resumeListenClock() {
        if (listenAnchorMs == 0L) listenAnchorMs = SystemClock.elapsedRealtime()
    }

    private fun pauseListenClock() {
        if (listenAnchorMs > 0L) {
            listenedAccumMs += SystemClock.elapsedRealtime() - listenAnchorMs
            listenAnchorMs = 0L
        }
    }

    private fun currentListenedMs(): Long =
        listenedAccumMs + if (listenAnchorMs > 0L) SystemClock.elapsedRealtime() - listenAnchorMs else 0L

    private fun checkAndHandleSleepWake(trigger: String): Long {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowUptime = SystemClock.uptimeMillis()
        val delta = PlaybackBufferPolicy.deepSleepDeltaMs(
            prevElapsedMs = lastClockElapsedMs,
            prevUptimeMs = lastClockUptimeMs,
            nowElapsedMs = nowElapsed,
            nowUptimeMs = nowUptime
        )
        lastClockElapsedMs = nowElapsed
        lastClockUptimeMs = nowUptime
        if (delta >= PlaybackBufferPolicy.STR_DEEP_SLEEP_THRESHOLD_MS) {
            wakeGuardUntilElapsedMs = maxOf(wakeGuardUntilElapsedMs, nowElapsed + PlaybackBufferPolicy.WAKE_GUARD_MS)
            val activelyPlaying = exoPlayer?.isPlaying == true
            if (!activelyPlaying) {
                pendingWakeResetOnResume = true
                lineRacer.clearCache()
                scope.launch(Dispatchers.IO) {
                    runCatching { okHttpClient.connectionPool.evictAll() }
                }
            }
            DiagLogger.log("WAKE", "STR sleep detected (${delta}ms) via $trigger (playing=$activelyPlaying)")
        }
        return delta
    }

    private fun registerScreenWakeReceiver() {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                if (intent?.action != Intent.ACTION_SCREEN_ON) return
                mainHandler.post {
                    val delta = checkAndHandleSleepWake("screen_on")
                    val st = currentStation
                    val p = exoPlayer
                    val sinceByte = System.currentTimeMillis() - transferStats.lastByteAtMs.get()
                    if (p != null && st != null && PlaybackBufferPolicy.shouldReconnectActiveOnWake(
                            deepSleepDeltaMs = delta,
                            playWhenReady = p.playWhenReady,
                            isPlaying = p.isPlaying,
                            userPaused = userPaused,
                            msSinceLastByte = sinceByte
                        )
                    ) {
                        DiagLogger.log("WAKE", "screen_on after STR (${delta}ms, silence=${sinceByte}ms) -> clean reconnect")
                        p.stop()
                        p.clearMediaItems()
                        playStation(st, forcedLineIndex = currentLineIndex.takeIf { it in st.lines.indices })
                    }
                }
            }
        }
        runCatching {
            ContextCompat.registerReceiver(
                appCtx,
                receiver,
                IntentFilter(Intent.ACTION_SCREEN_ON),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            screenWakeReceiver = receiver
        }
    }

    private fun dispatch(event: PlaybackEvent) {
        _snapshot.update { PlaybackStateReducer.reduce(it, event) }
    }

    companion object {
        private const val SOFT_FADE_START_VOL = 0.12f
    }
}
