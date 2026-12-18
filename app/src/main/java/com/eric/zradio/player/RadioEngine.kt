package com.eric.zradio.player

import android.content.ComponentName
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    @Volatile var carModeActive: Boolean = false
        private set

    private var exoPlayer: ExoPlayer? = null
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
    private var reconnectAttempt = 0

    private var sleepEndAtMs = 0L
    private var raceJob: Job? = null
    private var reconnectJob: Job? = null
    private var tickerJob: Job? = null
    private var noticeClearJob: Job? = null

    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    @Volatile private var lastNetwork: Network? = null

    init {
        registerNetworkCallback()
    }

    fun getOrCreatePlayer(): ExoPlayer {
        exoPlayer?.let { return it }
        val loadControl = buildLoadControl(carModeActive)
        val renderersFactory = object : DefaultRenderersFactory(appCtx) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(loudnessProcessor))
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
        ensureMetricsTicker()
        DiagLogger.log("ENGINE", "ExoPlayer Media3 initialized (carMode=$carModeActive, readTimeout=12s)")
        return player
    }

    private fun buildLoadControl(car: Boolean): DefaultLoadControl {
        // Strictly cap rebuffer threshold <= 3000ms so 1x progressive live streams NEVER deadlock!
        val startMs = if (car) 2500 else 1800
        val rebufferMs = if (car) 3000 else 2400
        val minBufMs = if (car) 30_000 else 25_000
        val maxBufMs = 90_000
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(minBufMs, maxBufMs, startMs, rebufferMs)
            .setBackBuffer(20_000, false)
            .build()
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

    fun applySettings(dynEq: Boolean, offsetDb: Float, carMode: Boolean) {
        loudnessProcessor.enabled = dynEq
        loudnessProcessor.offsetDb = offsetDb
        carModeActive = carMode
    }

    fun playStation(station: Station, forcedLineIndex: Int? = null) {
        if (station.lines.isEmpty()) return
        attachMediaSessionService()
        userPaused = false
        reconnectAttempt = 0
        reconnectJob?.cancel()
        raceJob?.cancel()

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
        raceJob?.cancel()
        reconnectJob?.cancel()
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
        attachMediaSessionService()
        userPaused = false
        reconnectAttempt = 0
        reconnectJob?.cancel()
        val p = getOrCreatePlayer()
        p.volume = 1f
        val state = p.playbackState
        if (state == Player.STATE_IDLE || state == Player.STATE_ENDED || currentLine == null) {
            playStation(st, forcedLineIndex = currentLineIndex.takeIf { it in st.lines.indices })
        } else {
            bufferingEnteredAtMs = SystemClock.elapsedRealtime()
            transferStats.reset()
            p.playWhenReady = true
            p.play()
            if (p.isPlaying) {
                dispatch(PlaybackEvent.PlayerReadyPlaying(p.totalBufferedDuration.coerceAtLeast(0L)))
            } else {
                dispatch(PlaybackEvent.PlayerBuffering(p.totalBufferedDuration.coerceAtLeast(0L)))
            }
        }
        DiagLogger.log("CTRL", "resume station=${st.name}")
    }

    fun nextStation() {
        if (queue.isEmpty()) return
        val cur = currentStation
        val idx = if (cur == null) -1 else queue.indexOfFirst { it.id == cur.id }
        val next = queue[(idx + 1).mod(queue.size)]
        playStation(next)
    }

    fun prevStation() {
        if (queue.isEmpty()) return
        val cur = currentStation
        val idx = if (cur == null) 0 else queue.indexOfFirst { it.id == cur.id }.coerceAtLeast(0)
        val prev = queue[(idx - 1).mod(queue.size)]
        playStation(prev)
    }

    fun setSleepTimerMinutes(minutes: Int) {
        sleepEndAtMs = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
        if (minutes > 0) ensureMetricsTicker()
        exoPlayer?.volume = 1f
        DiagLogger.log("SLEEP", if (minutes <= 0) "cancelled" else "armed for ${minutes}m")
    }

    fun stopAll() {
        userPaused = true
        raceJob?.cancel()
        reconnectJob?.cancel()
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

        dispatch(PlaybackEvent.StartBuffering(station, lineIdx, line, latencyMs))
        DiagLogger.log(
            "PLAY",
            "station=${station.name}(id=${station.id}) L${lineIdx + 1}/${station.lines.size} " +
                "[${line.protocol.badge}/${line.clusterId}] lat=${latencyMs ?: -1}ms"
        )

        val player = getOrCreatePlayer()
        player.volume = 1f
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
            // Native Media3 live playback speed control: smoothly preserves cushion without forced seekBack!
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
        resumeListenClock()
        dispatch(PlaybackEvent.PlayerReadyPlaying(bufMs))
        DiagLogger.log("PLAYING", "L${currentLineIndex + 1} buf=${bufMs}ms")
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
                delay(500L)
                val p = exoPlayer
                val nowElapsed = SystemClock.elapsedRealtime()
                val bufMs = p?.totalBufferedDuration?.coerceAtLeast(0L) ?: 0L

                // Mark cluster healthy after 12s of sustained clean playback
                if (linePlayedCleanly && playingStartedAtMs > 0L && nowElapsed - playingStartedAtMs >= 12_000L) {
                    currentLine?.let { circuitBreaker.recordSuccess(it.clusterId) }
                    playingStartedAtMs = 0L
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

    private fun dispatch(event: PlaybackEvent) {
        _snapshot.update { PlaybackStateReducer.reduce(it, event) }
    }
}
