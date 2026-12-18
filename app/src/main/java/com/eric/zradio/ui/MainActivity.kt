package com.eric.zradio.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.model.CarModeOption
import com.eric.zradio.model.Station
import com.eric.zradio.model.StationTab
import com.eric.zradio.model.ThemeMode
import com.eric.zradio.ui.components.AddCustomStationDialog
import com.eric.zradio.ui.components.CarLayout
import com.eric.zradio.ui.components.LineSwitcherDialog
import com.eric.zradio.ui.components.NowPlayingSheet
import com.eric.zradio.ui.components.PhoneLayout
import com.eric.zradio.ui.components.SettingsAndDiagDialog
import com.eric.zradio.ui.components.ScheduleDialog
import com.eric.zradio.ui.components.SleepTimerDialog
import com.eric.zradio.ui.theme.LocalRadioPalette
import com.eric.zradio.ui.theme.ZRadioTheme

class MainActivity : ComponentActivity() {

    private val viewModel: RadioViewModel by viewModels()
    private val openNowPlayingSignal = mutableStateOf(false)

    private val notifPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        DiagLogger.log("PERM", "POST_NOTIFICATIONS granted=$granted")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        requestNotificationPermissionIfNeeded()
        handleLaunchIntent(intent)

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val cfg = LocalConfiguration.current
            val isLandscapeWide = cfg.orientation == Configuration.ORIENTATION_LANDSCAPE && cfg.screenWidthDp >= 720
            val useCarUi = when (state.prefs.carModeOption) {
                CarModeOption.ON -> true
                CarModeOption.OFF -> false
                CarModeOption.AUTO -> state.isHardwareCar || isLandscapeWide
            }

            // Keep screen on during Driving / Car mode when enabled
            LaunchedEffect(useCarUi, state.prefs.keepScreenOnInCar) {
                if (useCarUi && state.prefs.keepScreenOnInCar) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }

            var showNowPlaying by remember { mutableStateOf(false) }
            var showLines by remember { mutableStateOf(false) }
            var showSleep by remember { mutableStateOf(false) }
            var showSettings by remember { mutableStateOf(false) }
            var showAddCustom by remember { mutableStateOf(false) }
            var showSchedule by remember { mutableStateOf(false) }
            var scheduleStation by remember { mutableStateOf<Station?>(null) }
            var focusProgramId by remember { mutableStateOf<Int?>(null) }

            LaunchedEffect(openNowPlayingSignal.value) {
                if (openNowPlayingSignal.value) {
                    showNowPlaying = true
                    openNowPlayingSignal.value = false
                }
            }

            LaunchedEffect(state.toastMessage) {
                val msg = state.toastMessage
                if (msg != null) {
                    Toast.makeText(this@MainActivity, msg, Toast.LENGTH_SHORT).show()
                    viewModel.clearToast()
                }
            }

            ZRadioTheme(themeMode = state.prefs.themeMode) {
                // Dynamically sync status & navigation bar icon contrast to active dark/light theme!
                val isDark = LocalRadioPalette.current.isDark
                LaunchedEffect(isDark) {
                    enableEdgeToEdge(
                        statusBarStyle = if (isDark) SystemBarStyle.dark(Color.TRANSPARENT)
                        else SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x66, 0, 0, 0)),
                        navigationBarStyle = if (isDark) SystemBarStyle.dark(Color.TRANSPARENT)
                        else SystemBarStyle.light(Color.TRANSPARENT, Color.argb(0x66, 0, 0, 0))
                    )
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    controller.isAppearanceLightStatusBars = !isDark
                    controller.isAppearanceLightNavigationBars = !isDark
                }

                if (useCarUi) {
                    CarLayout(
                        state = state,
                        onSelectTab = viewModel::selectTab,
                        onPlayStation = viewModel::playStation,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onToggleReorderMode = { viewModel.toggleReorderFavoritesMode() },
                        onMoveFavoriteUp = viewModel::moveFavoriteUp,
                        onMoveFavoriteDown = viewModel::moveFavoriteDown,
                        onPinFavoriteToTop = viewModel::pinFavoriteToTop,
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onNext = viewModel::nextStation,
                        onPrev = viewModel::prevStation,
                        onOpenLines = { if (state.playback.station != null) showLines = true },
                        onOpenSleep = { showSleep = true },
                        onOpenSettings = { showSettings = true },
                        onExitCarMode = { viewModel.setCarModeOption(CarModeOption.OFF) },
                        onCycleTheme = viewModel::cycleTheme
                    )
                } else {
                    PhoneLayout(
                        state = state,
                        onSelectTab = viewModel::selectTab,
                        onSelectCategory = viewModel::selectCategory,
                        onSearchChange = viewModel::updateSearch,
                        onPlayStation = viewModel::playStation,
                        onToggleFavorite = viewModel::toggleFavorite,
                        onToggleReorderMode = { viewModel.toggleReorderFavoritesMode() },
                        onSaveFavoritesOrder = viewModel::saveFavoritesOrder,
                        onMoveFavoriteUp = viewModel::moveFavoriteUp,
                        onMoveFavoriteDown = viewModel::moveFavoriteDown,
                        onPinFavoriteToTop = viewModel::pinFavoriteToTop,
                        onToggleCycleFavoritesOnly = { viewModel.setCycleFavoritesOnly(!state.prefs.cycleFavoritesOnly) },
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onNext = viewModel::nextStation,
                        onPrev = viewModel::prevStation,
                        onOpenNowPlaying = { showNowPlaying = true },
                        onOpenLines = { if (state.playback.station != null) showLines = true },
                        onOpenSleep = { showSleep = true },
                        onOpenSchedule = {
                            scheduleStation = null
                            focusProgramId = null
                            showSchedule = true
                        },
                        onOpenNextProgram = {
                            scheduleStation = null
                            focusProgramId = state.nextProgram?.id
                            showSchedule = true
                        },
                        onScheduleStation = {
                            scheduleStation = it
                            focusProgramId = null
                            showSchedule = true
                        },
                        onOpenSettings = { showSettings = true },
                        onOpenAddCustom = { showAddCustom = true },
                        onToggleCarMode = { viewModel.setCarModeOption(CarModeOption.ON) },
                        onCycleTheme = viewModel::cycleTheme
                    )
                }

                if (showNowPlaying) {
                    NowPlayingSheet(
                        state = state,
                        healthProvider = viewModel::clusterHealth,
                        onDismiss = { showNowPlaying = false },
                        onTogglePlayPause = viewModel::togglePlayPause,
                        onPrev = viewModel::prevStation,
                        onNext = viewModel::nextStation,
                        onToggleFav = { state.playback.station?.let(viewModel::toggleFavorite) },
                        onSelectLine = viewModel::selectLine,
                        onOpenSleep = { showSleep = true },
                        onChangeStationTrimDb = viewModel::setStationTrimDb
                    )
                }

                if (showLines) {
                    LineSwitcherDialog(
                        state = state,
                        healthProvider = viewModel::clusterHealth,
                        onSelectLine = viewModel::selectLine,
                        onDismiss = { showLines = false }
                    )
                }

                if (showSleep) {
                    SleepTimerDialog(
                        remainingSec = state.playback.sleepRemainingSec,
                        onPickMinutes = viewModel::setSleepMinutes,
                        onDismiss = { showSleep = false }
                    )
                }

                if (showAddCustom) {
                    AddCustomStationDialog(
                        onAdd = viewModel::addCustomStation,
                        onDismiss = { showAddCustom = false }
                    )
                }

                if (showSchedule) {
                    ScheduleDialog(
                        programs = state.activePrograms,
                        lanes = state.lanes,
                        activeLaneId = state.activeLaneId,
                        stations = state.allStations,
                        favoriteIds = state.prefs.favorites,
                        recentIds = state.prefs.history,
                        playingStationId = state.playback.station?.id,
                        playbackActive = state.playback.isActive,
                        autoEnabled = state.prefs.scheduleAutoEnabled,
                        next = state.nextProgram,
                        prefilledStation = scheduleStation,
                        focusProgramId = focusProgramId,
                        onToggleAuto = viewModel::setScheduleAutoEnabled,
                        onSelectLane = viewModel::setActiveLane,
                        onAddLane = viewModel::addLane,
                        onRenameLane = viewModel::renameLane,
                        onDeleteLane = viewModel::deleteLane,
                        onAdd = viewModel::addProgram,
                        onUpdate = viewModel::updateProgram,
                        onRemove = viewModel::removeProgram,
                        onPlay = {
                            viewModel.playStation(it)
                            showSchedule = false
                        },
                        onDismiss = { showSchedule = false }
                    )
                }

                if (showSettings) {
                    SettingsAndDiagDialog(
                        state = state,
                        onSetTheme = viewModel::setThemeMode,
                        onSetCarMode = viewModel::setCarModeOption,
                        onSetDynEq = viewModel::setDynEq,
                        onSetDynEqOffset = viewModel::setDynEqOffsetDb,
                        onSetAutoResumeOnStart = viewModel::setAutoResumeOnStart,
                        onSetKeepScreenOnInCar = viewModel::setKeepScreenOnInCar,
                        onExportDiag = { viewModel.exportDiagnostics {} },
                        onShareDiag = {
                            viewModel.exportDiagnostics { res ->
                                shareFile(res.file)
                            }
                        },
                        onDismiss = { showSettings = false }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleLaunchIntent(intent)
    }

    private fun handleLaunchIntent(intent: Intent?) {
        if (!com.eric.zradio.BuildConfig.DEBUG || intent == null) return
        val seedFavs = intent.getStringExtra("seed_favorites")
        if (!seedFavs.isNullOrBlank()) {
            val ids = seedFavs.split(",").mapNotNull { it.trim().toIntOrNull() }
            if (ids.isNotEmpty()) {
                viewModel.saveFavoritesOrder(ids)
                viewModel.selectTab(StationTab.FAVORITES)
            }
        }
        val tabKey = intent.getStringExtra("select_tab")
        if (!tabKey.isNullOrBlank()) {
            StationTab.entries.firstOrNull { it.key.equals(tabKey, ignoreCase = true) }
                ?.let(viewModel::selectTab)
        }
        if (intent.hasExtra("reorder_mode")) {
            viewModel.toggleReorderFavoritesMode(intent.getBooleanExtra("reorder_mode", false))
        }
        val themeStr = intent.getStringExtra("theme_mode")
        if (!themeStr.isNullOrBlank()) {
            runCatching { ThemeMode.valueOf(themeStr.uppercase()) }.onSuccess(viewModel::setThemeMode)
        }
        val stationId = intent.getIntExtra("play_station_id", -1)
        val forcedLine = intent.getIntExtra("play_line_index", -1)
        if (stationId > 0) {
            DiagLogger.log("INTENT", "play_station_id=$stationId line=$forcedLine")
            viewModel.playStationById(stationId, forcedLineIndex = forcedLine.takeIf { it >= 0 })
        }
        val carMode = intent.getStringExtra("car_mode")
        if (carMode != null) {
            runCatching { CarModeOption.valueOf(carMode.uppercase()) }
                .onSuccess { viewModel.setCarModeOption(it) }
        }
        if (intent.getBooleanExtra("open_now_playing", false)) {
            openNowPlayingSignal.value = true
        }
        if (intent.getBooleanExtra("next_station", false)) {
            viewModel.nextStation()
        }
        if (intent.getBooleanExtra("export_diag", false)) {
            viewModel.exportDiagnostics {}
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < 33) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED
        ) return
        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun shareFile(file: java.io.File) {
        runCatching {
            val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "ZRadio 诊断日志")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "分享 ZRadio 诊断日志"))
        }.onFailure {
            Toast.makeText(this, "分享失败：${it.message}", Toast.LENGTH_SHORT).show()
        }
    }
}
