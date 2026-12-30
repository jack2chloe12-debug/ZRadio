package com.eric.zradio.ui

import android.app.Application
import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eric.zradio.ZRadioApp
import com.eric.zradio.data.FavoritesReorder
import com.eric.zradio.data.UserPrefsSnapshot
import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.model.CarModeOption
import com.eric.zradio.model.PlaybackSnapshot
import com.eric.zradio.model.Program
import com.eric.zradio.model.ProgramList
import com.eric.zradio.model.ProgramSchedule
import com.eric.zradio.model.ProgramTiming
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.ScheduleLane
import com.eric.zradio.model.ScheduleLanes
import com.eric.zradio.model.Station
import com.eric.zradio.model.StationTab
import com.eric.zradio.model.AccentStyle
import com.eric.zradio.model.ThemeMode
import com.eric.zradio.player.ClusterCircuitBreaker
import com.eric.zradio.player.ProgramAlarms
import com.eric.zradio.replay.ReplayPlaybackState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import java.util.Calendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RadioUiState(
    val allStations: List<Station> = emptyList(),
    val visibleStations: List<Station> = emptyList(),
    val tabCounts: Map<StationTab, Int> = emptyMap(),
    val selectedTab: StationTab = StationTab.ALL,
    val selectedCategory: String = "全部",
    val searchQuery: String = "",
    val reorderFavoritesMode: Boolean = false,
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val replayPlayback: ReplayPlaybackState = ReplayPlaybackState(),
    val prefs: UserPrefsSnapshot = UserPrefsSnapshot(),
    val programs: List<Program> = emptyList(),
    val activePrograms: List<Program> = emptyList(),
    val lanes: List<ScheduleLane> = emptyList(),
    val activeLaneId: Int = 1,
    val scheduleNotice: String? = null,
    val nextProgram: Program? = null,
    val isHardwareCar: Boolean = false,
    val toastMessage: String? = null,
    val prefsLoaded: Boolean = false
) {
    fun isFavorite(stationId: Int): Boolean = prefs.favorites.contains(stationId)
    fun currentStationTrimDb(): Float =
        playback.station?.let { prefs.stationTrimDb[it.id] ?: 0f } ?: 0f
}

class RadioViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as ZRadioApp
    private val repo = app.stationRepository
    private val prefs = app.preferences
    val engine = app.engine

    private val selectedTab = MutableStateFlow(StationTab.ALL)
    private val selectedCategory = MutableStateFlow("全部")
    private val searchQuery = MutableStateFlow("")
    private val reorderFavoritesMode = MutableStateFlow(false)
    private val toastMessage = MutableStateFlow<String?>(null)
    private val isHardwareCar = detectHardwareCar(application)
    private val isLandscapeWide = MutableStateFlow(false)
    private var receivedManualPlayback = false
    private var tabExplicitlySelected = false
    private val nextProgram = MutableStateFlow<Program?>(null)
    private val scheduleNotice = MutableStateFlow<ProgramAlarms.SwitchNotice?>(null)
    private val preferences = prefs.snapshotFlow.distinctUntilChanged()
        .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    private val stationLibrary = preferences
        .map { it.customStationsJson to it.blocked }
        .distinctUntilChanged()
        .map { (json, blocked) -> withContext(Dispatchers.IO) { repo.allStations(json, blocked) } }
        .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    private val libraryWithCounts = combine(
        stationLibrary,
        preferences.map { ListPreferences(it.favorites, it.history) }.distinctUntilChanged()
    ) { all, listPrefs ->
        withContext(Dispatchers.Default) {
            StationLibrary(all, listPrefs, repo.countStations(all, listPrefs.favorites, listPrefs.history))
        }
    }

    private val schedule = preferences
        .map { ScheduleInputs(it.programsJson, it.lanesJson, it.activeLaneId, it.scheduleAutoEnabled) }
        .distinctUntilChanged()
        .map { (programs, lanes, activeId, enabled) ->
            withContext(Dispatchers.Default) { ProgramSchedule.fromStored(programs, lanes, activeId, enabled) }
        }
        .shareIn(viewModelScope, SharingStarted.Eagerly, replay = 1)

    private val stationList = combine(
        libraryWithCounts, selectedTab, selectedCategory, searchQuery,
        preferences.map { it.cycleFavoritesOnly }.distinctUntilChanged()
    ) { library, tab, category, query, favoritesOnly ->
        val currentCategory = if (tab == StationTab.FAVORITES) "全部" else category
        val (visible, queue) = withContext(Dispatchers.Default) {
            val (all, listPrefs) = library
            val filtered = repo.filterStations(all, tab, currentCategory, query, listPrefs.favorites, listPrefs.history)
            filtered to FavoritesReorder.resolveQueue(all, filtered, listPrefs.favorites, favoritesOnly, tab == StationTab.FAVORITES)
        }
        engine.setQueue(queue)
        StationList(library, visible, tab, currentCategory, query)
    }

    private val libraryState = combine(stationList, preferences, schedule, reorderFavoritesMode, toastMessage) {
        stations, prefSnap, programs, reorder, toast ->
        RadioUiState(
            allStations = stations.library.stations,
            visibleStations = stations.visible,
            tabCounts = stations.library.counts,
            selectedTab = stations.tab,
            selectedCategory = stations.category,
            searchQuery = stations.query,
            reorderFavoritesMode = reorder && stations.tab == StationTab.FAVORITES,
            prefs = prefSnap,
            programs = programs.programs,
            activePrograms = programs.activePrograms,
            lanes = programs.lanes,
            activeLaneId = programs.activeLaneId,
            isHardwareCar = isHardwareCar,
            toastMessage = toast,
            prefsLoaded = true
        )
    }

    val uiState: StateFlow<RadioUiState> = combine(
        libraryState, engine.snapshot, nextProgram, scheduleNotice
    ) { state, playback, next, notice ->
        val noticeText = notice?.takeIf { state.prefs.scheduleAutoEnabled }?.let {
            if (it.blockedByReplay) {
                "${it.timeLabel} · 节目单到点，正在回放未切台"
            } else if (playback.station?.id == it.stationId) {
                val action = when (playback.status) {
                    is PlaybackStatus.Playing -> "已切到"
                    is PlaybackStatus.Error -> "连接失败"
                    else -> "正在连接"
                }
                "${it.timeLabel} · $action ${it.stationName}"
            } else null
        }
        state.copy(playback = playback, nextProgram = next, scheduleNotice = noticeText)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, RadioUiState(isHardwareCar = isHardwareCar))

    private data class ListPreferences(val favorites: List<Int>, val history: List<Int>)
    private data class StationLibrary(
        val stations: List<Station>,
        val prefs: ListPreferences,
        val counts: Map<StationTab, Int>
    )
    private data class StationList(
        val library: StationLibrary,
        val visible: List<Station>,
        val tab: StationTab,
        val category: String,
        val query: String
    )
    private data class ScheduleInputs(val programs: String, val lanes: String, val activeLaneId: Int, val enabled: Boolean)
    private data class PlaybackSettings(
        val dynamicEq: Boolean,
        val offsetDb: Float,
        val car: Boolean,
        val largeAudioBuffer: Boolean
    )

    private fun settingsFor(
        prefSnap: UserPrefsSnapshot,
        stationId: Int?,
        landscapeWide: Boolean = isLandscapeWide.value
    ): PlaybackSettings {
        val car = when (prefSnap.carModeOption) {
            CarModeOption.ON -> true
            CarModeOption.OFF -> false
            CarModeOption.AUTO -> isHardwareCar || landscapeWide
        }
        val trim = prefSnap.stationTrimDb[stationId] ?: 0f
        return PlaybackSettings(
            dynamicEq = prefSnap.dynEqEnabled,
            offsetDb = prefSnap.dynEqOffsetDb + trim,
            car = car,
            largeAudioBuffer = prefSnap.largeAudioBuffer
        )
    }

    fun setLandscapeWide(wide: Boolean) {
        isLandscapeWide.value = wide
    }

    fun selectTab(tab: StationTab) {
        tabExplicitlySelected = true
        selectedTab.value = tab
        selectedCategory.value = "全部"
        if (tab != StationTab.FAVORITES) {
            reorderFavoritesMode.value = false
        }
        if (tab == StationTab.FAVORITES && searchQuery.value.isNotEmpty()) {
            searchQuery.value = ""
        }
    }

    fun selectCategory(category: String) {
        selectedCategory.value = category
    }

    fun updateSearch(q: String) {
        searchQuery.value = q
        if (q.isNotBlank() && selectedTab.value == StationTab.FAVORITES) {
            reorderFavoritesMode.value = false
            selectedTab.value = StationTab.ALL
        }
    }

    fun toggleReorderFavoritesMode(force: Boolean? = null) {
        val next = force ?: !reorderFavoritesMode.value
        reorderFavoritesMode.value = next
        if (next && selectedTab.value != StationTab.FAVORITES) {
            selectedTab.value = StationTab.FAVORITES
        }
    }

    fun saveFavoritesOrder(orderedIds: List<Int>) {
        viewModelScope.launch {
            prefs.setFavoritesOrder(orderedIds)
        }
    }

    fun moveFavoriteUp(stationId: Int) {
        viewModelScope.launch { prefs.moveFavoriteById(stationId, -1) }
    }

    fun moveFavoriteDown(stationId: Int) {
        viewModelScope.launch { prefs.moveFavoriteById(stationId, +1) }
    }

    fun pinFavoriteToTop(stationId: Int) {
        viewModelScope.launch {
            prefs.pinFavoriteToTop(stationId)
            showToast("已置顶")
        }
    }

    fun setCycleFavoritesOnly(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setCycleFavoritesOnly(enabled)
            showToast(if (enabled) "切台将仅在收藏列表中循环" else "切台跟随当前电台列表")
        }
    }

    fun setAutoResumeOnStart(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoResumeOnStart(enabled) }
    }

    fun setKeepScreenOnInCar(enabled: Boolean) {
        viewModelScope.launch { prefs.setKeepScreenOnInCar(enabled) }
    }

    fun setLargeAudioBuffer(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setLargeAudioBuffer(enabled)
            showToast(if (enabled) "已开启音频大缓冲（抗冷启/唤醒卡顿）" else "已切回标准音频缓冲")
        }
    }

    fun setStationTrimDb(stationId: Int, trimDb: Float) {
        viewModelScope.launch { prefs.setStationTrimDb(stationId, trimDb) }
    }

    fun playStation(station: Station) {
        noteManualPlayback()
        val cur = engine.snapshot.value.station
        if (cur?.id == station.id) {
            engine.togglePlayPause()
        } else {
            engine.playStation(station)
        }
    }

    fun playStationById(stationId: Int, forcedLineIndex: Int? = null) {
        noteManualPlayback()
        viewModelScope.launch {
            val all = stationLibrary.first()
            val target = all.firstOrNull { it.id == stationId } ?: return@launch
            engine.playStation(target, forcedLineIndex = forcedLineIndex)
        }
    }

    private fun noteManualPlayback() {
        receivedManualPlayback = true
        ProgramAlarms.noteManualAction()
    }

    fun selectLine(index: Int) {
        noteManualPlayback()
        engine.selectLine(index)
    }

    fun togglePlayPause() {
        noteManualPlayback()
        engine.togglePlayPause()
    }

    /** 实验分支回放页使用独立点播播放器；开始回放前先暂停正在直播的引擎，避免两路声音叠加。 */
    fun pauseForReplay() {
        if (engine.snapshot.value.isActive) engine.pause()
    }

    fun nextStation() {
        noteManualPlayback()
        engine.nextStation()
    }

    fun prevStation() {
        noteManualPlayback()
        engine.prevStation()
    }

    fun setSleepMinutes(minutes: Int) {
        engine.setSleepTimerMinutes(minutes)
        showToast(if (minutes <= 0) "已取消定时关闭" else "${minutes} 分钟后柔和淡出暂停")
    }

    fun toggleFavorite(station: Station) {
        viewModelScope.launch {
            val wasFav = uiState.value.isFavorite(station.id)
            prefs.toggleFavorite(station.id)
            showToast(if (wasFav) "已取消收藏 ${station.name}" else "已收藏 ${station.name}")
        }
    }

    fun cycleTheme() {
        viewModelScope.launch {
            val next = when (uiState.value.prefs.themeMode) {
                ThemeMode.DARK -> ThemeMode.LIGHT
                ThemeMode.LIGHT -> ThemeMode.SYSTEM
                ThemeMode.SYSTEM -> ThemeMode.DARK
            }
            prefs.setThemeMode(next)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefs.setThemeMode(mode) }
    }

    fun setAccentStyle(style: AccentStyle) {
        viewModelScope.launch { prefs.setAccentStyle(style) }
    }

    fun setCarModeOption(option: CarModeOption) {
        viewModelScope.launch { prefs.setCarModeOption(option) }
    }

    fun setDynEq(enabled: Boolean) {
        viewModelScope.launch { prefs.setDynEq(enabled) }
    }

    fun setDynEqOffsetDb(db: Float) {
        viewModelScope.launch { prefs.setDynEqOffsetDb(db) }
    }

    fun addCustomStation(name: String, url: String, frequency: String, category: String) {
        noteManualPlayback()
        viewModelScope.launch {
            val created = prefs.addCustomStation(name, url, frequency, category)
            showToast("已添加自定义电台：${created.name}")
            selectedTab.value = StationTab.CUSTOM
            engine.playStation(created)
        }
    }

    fun exportDiagnostics(onDone: (DiagLogger.ExportResult) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val res = DiagLogger.exportReport(app, engine.snapshot.value)
            launch(Dispatchers.Main) {
                showToast("诊断日志已导出：${res.displayPath}")
                onDone(res)
            }
        }
    }

    fun clusterHealth(clusterId: String): ClusterCircuitBreaker.ClusterHealth =
        engine.circuitBreaker.healthOf(clusterId)

    private fun editSchedule(transform: (ProgramSchedule) -> ProgramSchedule) {
        viewModelScope.launch {
            prefs.editSchedule(transform)
        }
    }

    fun setActiveLane(id: Int) = editSchedule { current ->
        if (current.lanes.any { it.id == id }) current.copy(activeLaneId = id) else current
    }

    fun addLane(name: String) = editSchedule { current ->
        val lanes = ScheduleLanes.add(current.lanes, name)
        current.copy(lanes = lanes, activeLaneId = lanes.last().id)
    }

    fun renameLane(id: Int, name: String) = editSchedule { current ->
        current.copy(lanes = ScheduleLanes.rename(current.lanes, id, name))
    }

    fun deleteLane(id: Int) = editSchedule { current ->
        if (current.lanes.size <= 1) return@editSchedule current
        val remaining = ScheduleLanes.remove(current.lanes, id)
        current.copy(
            lanes = remaining,
            activeLaneId = if (current.activeLaneId == id) remaining.first().id else current.activeLaneId,
            programs = ProgramList.removeLane(current.programs, id)
        )
    }

    fun addProgram(name: String, stationId: Int, minuteOfDay: Int, daysMask: Int, laneId: Int) {
        if (stationId <= 0) return
        editSchedule { current ->
            val lane = laneId.takeIf { id -> current.lanes.any { it.id == id } } ?: current.activeLaneId
            current.copy(programs = ProgramList.add(current.programs, name, stationId, minuteOfDay, daysMask, lane))
        }
    }

    fun updateProgram(id: Int, name: String, stationId: Int, minuteOfDay: Int, daysMask: Int, laneId: Int) {
        if (stationId <= 0) return
        editSchedule { current ->
            val programs = ProgramList.update(current.programs, id, name, stationId, minuteOfDay, daysMask)
            current.copy(programs = programs.map {
                if (it.id == id && current.lanes.any { lane -> lane.id == laneId }) it.copy(laneId = laneId) else it
            })
        }
    }

    fun setScheduleAutoEnabled(enabled: Boolean) = editSchedule { it.copy(enabled = enabled) }

    fun removeProgram(id: Int) = editSchedule { current ->
        current.copy(programs = ProgramList.remove(current.programs, id))
    }

    fun clearToast() {
        toastMessage.value = null
    }

    private fun showToast(msg: String) {
        toastMessage.value = msg
    }

    companion object {
        val CATEGORIES = listOf("全部", "新闻", "音乐", "交通", "财经", "文艺", "综合")

        private fun detectHardwareCar(context: Context): Boolean = runCatching {
            val pm = context.packageManager
            if (pm.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)) return true
            val uiType = context.resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK
            if (uiType == Configuration.UI_MODE_TYPE_CAR) return true
            val umm = context.getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
            umm?.currentModeType == Configuration.UI_MODE_TYPE_CAR
        }.getOrDefault(false)
    }

    init {
        viewModelScope.launch {
            val initial = preferences.first()
            val initialSettings = settingsFor(initial, initial.lastStationId.takeIf { it > 0 })
            engine.applySettings(
                initialSettings.dynamicEq,
                initialSettings.offsetDb,
                initialSettings.car,
                initialSettings.largeAudioBuffer
            )
            if (initial.favorites.isNotEmpty() && !tabExplicitlySelected && selectedTab.value == StationTab.ALL) {
                selectedTab.value = StationTab.FAVORITES
            }
            val all = stationLibrary.first()
            if (initial.autoResumeOnStart && !receivedManualPlayback && !engine.hasSelectedStation()) {
                all.firstOrNull { it.id == initial.lastStationId }?.let { last ->
                    val settings = settingsFor(initial, last.id)
                    engine.applySettings(settings.dynamicEq, settings.offsetDb, settings.car, settings.largeAudioBuffer)
                    DiagLogger.log("AUTO", "autoResumeOnStart -> ${last.name}(id=${last.id})")
                    engine.playStation(last)
                }
            }
        }
        viewModelScope.launch {
            combine(
                preferences,
                engine.snapshot.map { it.station?.id }.distinctUntilChanged(),
                isLandscapeWide,
                ::settingsFor
            )
                .distinctUntilChanged()
                .collect { engine.applySettings(it.dynamicEq, it.offsetDb, it.car, it.largeAudioBuffer) }
        }
        viewModelScope.launch {
            schedule.collect { ProgramAlarms.reschedule(app) }
        }
        viewModelScope.launch {
            schedule.collectLatest { state ->
                if (!state.enabled || state.activePrograms.isEmpty()) {
                    nextProgram.value = null
                    return@collectLatest
                }
                // Keep the same-minute fallback when the process is alive, including without exact permission.
                while (true) {
                    val now = Calendar.getInstance()
                    nextProgram.value = ProgramTiming.next(state.activePrograms, now)?.program
                    ProgramTiming.due(state.activePrograms, now)?.let { ProgramAlarms.playIfDue(app, it.key) }
                    delay(minOf(15_000L, 60_000L - now.timeInMillis % 60_000L))
                }
            }
        }
        viewModelScope.launch {
            ProgramAlarms.switchNotice.collectLatest { notice ->
                val remaining = notice?.let { 5_000L - (SystemClock.elapsedRealtime() - it.startedAt) } ?: 0L
                scheduleNotice.value = notice?.takeIf { remaining > 0 }
                if (notice?.blockedByReplay == true && remaining > 0) {
                    showToast("${notice.timeLabel} 节目单到点，正在回放未切台")
                }
                if (remaining > 0) {
                    delay(remaining)
                    scheduleNotice.value = null
                }
            }
        }
    }
}
