package com.eric.zradio.replay

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eric.zradio.ZRadioApp
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class ReplayViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = ReplayRepository(application)
    private val controller = (application as ZRadioApp).replayController
    private val mappingStore = ReplayMappingStore(application)

    /** ZRadio 内置电台 ID -> 已核对的喜马拉雅/蜻蜓 FM 回放身份。 */
    val stationLinks: Map<Int, List<ReplaySourceRef>> = mappingStore.links
    val mappedStationIds: Set<Int> get() = stationLinks.keys

    private val _uiState = MutableStateFlow(ReplayUiState())
    val uiState: StateFlow<ReplayUiState> = _uiState.asStateFlow()
    val playback: StateFlow<ReplayPlaybackState> = controller.state

    private val cache = mutableMapOf<ReplayPlatform, MutableList<ReplayStation>>()
    private val nextPage = mutableMapOf<ReplayPlatform, Int>()
    private val canMore = mutableMapOf<ReplayPlatform, Boolean>()
    private var stationsJob: Job? = null
    private var episodesJob: Job? = null
    private var focusedMode = false
    private var playResolveJob: Job? = null
    private var playRequestSeq = 0L

    init {
        controller.onStopped = {
            playRequestSeq++
            playResolveJob?.cancel()
            playResolveJob = null
        }
    }
    private var focusedLinks: Map<ReplayPlatform, ReplaySourceRef> = emptyMap()

    /** 从顶栏/车机「回放」进入：浏览平台完整目录。 */
    fun openDirectory() {
        val state = _uiState.value
        val cached = cache[state.platform]
        if (!focusedMode && !cached.isNullOrEmpty() && state.stations.isNotEmpty()) return
        focusedMode = false
        focusedLinks = emptyMap()
        if (cached.isNullOrEmpty()) {
            loadStations(state.platform, reset = true)
            return
        }
        val prevKey = state.selectedStation?.key
        _uiState.update {
            it.copy(
                stations = cached.toList(),
                stationsLoading = false,
                loadingMore = false,
                stationsError = null,
                canLoadMore = canMore[state.platform] == true,
                query = "",
                selectedStation = null,
                episodes = emptyList(),
                episodesLoading = false,
                episodesError = null,
                focusedPlatforms = emptyList()
            )
        }
        val target = cached.firstOrNull { it.key == prevKey } ?: cached.first()
        selectStation(target)
    }

    /**
     * 从某个 ZRadio 电台自己的「回放」按钮进入：只使用离线对应表里的外部 ID，不按名称临时猜。
     * 有喜马拉雅映射时优先喜马拉雅；切到另一平台时若该台也有映射则保持同一电台。
     */
    fun openForStation(stationId: Int): Boolean {
        val refs = stationLinks[stationId] ?: return false
        val preferred = refs.firstOrNull { it.platform == ReplayPlatform.XIMALAYA } ?: refs.first()
        focusedMode = true
        focusedLinks = refs.associateBy { it.platform }
        showFocused(preferred)
        return true
    }

    private fun showFocused(ref: ReplaySourceRef) {
        stationsJob?.cancel()
        episodesJob?.cancel()
        val target = ref.toReplayStation()
        _uiState.update {
            it.copy(
                platform = ref.platform,
                stations = listOf(target),
                stationsLoading = false,
                loadingMore = false,
                stationsError = null,
                canLoadMore = false,
                query = "",
                selectedStation = target,
                episodes = emptyList(),
                episodesLoading = false,
                episodesError = null,
                focusedPlatforms = focusedLinks.keys.toList()
            )
        }
        selectStation(target)
    }

    fun selectPlatform(platform: ReplayPlatform) {
        if (_uiState.value.platform == platform) return
        if (focusedMode) {
            val ref = focusedLinks[platform]
            if (ref != null) {
                showFocused(ref)
                return
            }
            focusedMode = false
            focusedLinks = emptyMap()
        }
        val cached = cache[platform]
        if (cached != null && cached.isNotEmpty()) {
            stationsJob?.cancel()
            episodesJob?.cancel()
            _uiState.update {
                it.copy(
                    platform = platform,
                    stations = cached.toList(),
                    stationsLoading = false,
                    loadingMore = false,
                    stationsError = null,
                    canLoadMore = canMore[platform] == true,
                    query = "",
                    selectedStation = null,
                    episodes = emptyList(),
                    episodesLoading = false,
                    episodesError = null,
                    focusedPlatforms = emptyList()
                )
            }
            selectStation(cached.first())
        } else {
            loadStations(platform, reset = true)
        }
    }

    fun refresh() {
        if (focusedMode) {
            _uiState.value.selectedStation?.let { selectStation(it) }
            return
        }
        loadStations(_uiState.value.platform, reset = true)
    }

    fun loadMore() = loadStations(_uiState.value.platform, reset = false)

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    private fun loadStations(platform: ReplayPlatform, reset: Boolean) {
        focusedMode = false
        focusedLinks = emptyMap()
        val current = _uiState.value
        if (!reset && (current.loadingMore || current.stationsLoading || !current.canLoadMore)) return
        if (reset) {
            stationsJob?.cancel()
            episodesJob?.cancel()
            cache.remove(platform)
            nextPage.remove(platform)
            canMore.remove(platform)
            _uiState.update {
                it.copy(
                    platform = platform,
                    stations = emptyList(),
                    stationsLoading = true,
                    loadingMore = false,
                    stationsError = null,
                    canLoadMore = false,
                    query = "",
                    selectedStation = null,
                    episodes = emptyList(),
                    episodesLoading = false,
                    episodesError = null,
                    focusedPlatforms = emptyList()
                )
            }
        } else {
            _uiState.update { it.copy(loadingMore = true, stationsError = null) }
        }
        val page = if (reset) 1 else (nextPage[platform] ?: 1)
        stationsJob = viewModelScope.launch {
            val result = runCatching { repo.loadStations(platform, page) }
            if (_uiState.value.platform != platform) return@launch
            result.onSuccess { data ->
                val list = cache.getOrPut(platform) { mutableListOf() }
                if (reset) list.clear()
                val known = list.mapTo(HashSet()) { it.key }
                list.addAll(data.stations.filter { known.add(it.key) })
                nextPage[platform] = page + 1
                val more = data.hasMore && platform == ReplayPlatform.XIMALAYA
                canMore[platform] = more
                _uiState.update {
                    it.copy(
                        stations = list.toList(),
                        stationsLoading = false,
                        loadingMore = false,
                        stationsError = null,
                        canLoadMore = more
                    )
                }
                if (_uiState.value.selectedStation == null && list.isNotEmpty()) selectStation(list.first())
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        stationsLoading = false,
                        loadingMore = false,
                        stationsError = friendly(e)
                    )
                }
            }
        }
    }

    fun selectStation(station: ReplayStation) {
        episodesJob?.cancel()
        _uiState.update {
            it.copy(
                selectedStation = station,
                episodes = emptyList(),
                episodesLoading = true,
                episodesError = null
            )
        }
        episodesJob = viewModelScope.launch {
            val result = runCatching { repo.loadEpisodes(station) }
            if (_uiState.value.selectedStation?.key != station.key) return@launch
            result.onSuccess { list ->
                _uiState.update {
                    it.copy(
                        episodes = list,
                        episodesLoading = false,
                        episodesError = if (list.isEmpty()) "近两天暂无可回放的已结束节目" else null
                    )
                }
            }.onFailure { e ->
                _uiState.update {
                    it.copy(
                        episodesLoading = false,
                        episodesError = friendly(e)
                    )
                }
            }
        }
    }

    fun playEpisode(episode: ReplayEpisode) {
        val stationName = _uiState.value.selectedStation?.name.orEmpty()
        playResolveJob?.cancel()
        val seq = ++playRequestSeq
        if (episode.platform != ReplayPlatform.QINGTING) {
            controller.play(episode, stationName)
            return
        }
        controller.markBuffering(episode, stationName)
        playResolveJob = viewModelScope.launch {
            val resolved = repo.resolveQingtingForPlay(episode)
            if (seq != playRequestSeq) return@launch
            controller.play(resolved, stationName)
        }
    }

    fun togglePlayback() {
        if (playResolveJob?.isActive == true) {
            controller.stop()
            return
        }
        controller.toggle()
    }

    fun pausePlayback() = controller.pause()

    fun seekTo(positionMs: Long) = controller.seekTo(positionMs)

    fun skipBy(deltaMs: Long) = controller.skipBy(deltaMs)

    fun setSleepMinutes(minutes: Int) = controller.setSleepTimerMinutes(minutes)

    fun closeReplay() {
        playRequestSeq++
        playResolveJob?.cancel()
        controller.stop()
    }

    private fun friendly(e: Throwable): String {
        val msg = e.message?.takeIf { it.isNotBlank() } ?: e.javaClass.simpleName
        return "获取失败：$msg"
    }
}
