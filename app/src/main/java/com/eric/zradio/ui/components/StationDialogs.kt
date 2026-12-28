package com.eric.zradio.ui.components

import android.view.View
import android.view.ViewParent
import android.view.Window
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import com.eric.zradio.BuildConfig
import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.model.CarModeOption
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.StreamProtocol
import com.eric.zradio.model.AccentStyle
import com.eric.zradio.model.ThemeMode
import com.eric.zradio.ui.theme.accentPreviewColor
import com.eric.zradio.player.ClusterCircuitBreaker
import com.eric.zradio.ui.RadioUiState
import com.eric.zradio.ui.theme.LocalRadioPalette
import kotlin.math.roundToInt

/**
 * A Material3 ModalBottomSheet lives in its own Dialog window, whose system-bar
 * appearance does NOT inherit the Activity's dynamic edge-to-edge settings.
 * Without this, opening the immersive player reverts the status bar to dark
 * icons (invisible on the dark surface) and paints an opaque light navigation
 * bar. This forces the dialog window to match the active theme.
 */
@Composable
private fun ApplySheetSystemBars(isDark: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, isDark) {
        // 1) Prefer the sheet's own Dialog window so colours are fully controlled.
        var window: Window? = null
        var parent: ViewParent? = view.parent
        while (parent != null) {
            if (parent is DialogWindowProvider) {
                window = parent.window
                break
            }
            parent = (parent as? View)?.parent
        }
        window?.let { w ->
            w.statusBarColor = Color.Transparent.toArgb()
            w.navigationBarColor = Color.Transparent.toArgb()
            val c = WindowCompat.getInsetsController(w, view)
            c.isAppearanceLightStatusBars = !isDark
            c.isAppearanceLightNavigationBars = !isDark
        }
        // 2) View-scoped controller as a guaranteed fallback (bound to the view's window).
        ViewCompat.getWindowInsetsController(view)?.let { c ->
            c.isAppearanceLightStatusBars = !isDark
            c.isAppearanceLightNavigationBars = !isDark
        }
        DiagLogger.log("UI", "sheet system bars: dialogWindow=${window != null} dark=$isDark")
        onDispose { }
    }
}

/**
 * Immersive Now-Playing Modal Bottom Sheet:
 * - Large stylized frequency dial + live 7-bar spectrum waveform
 * - Primary transport controls + Favorite + Sleep Timer countdown
 * - Embedded live route list (protocol, CDN cluster, measured latency, 1-tap switch)
 * - Per-station quick loudness trim slider (-6dB .. +6dB)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(
    state: RadioUiState,
    healthProvider: (String) -> ClusterCircuitBreaker.ClusterHealth,
    onDismiss: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleFav: () -> Unit,
    onSelectLine: (Int) -> Unit,
    onOpenSleep: () -> Unit,
    onChangeStationTrimDb: (Int, Float) -> Unit
) {
    val palette = LocalRadioPalette.current
    val pb = state.playback
    val st = pb.station ?: return
    val isPlaying = pb.status is PlaybackStatus.Playing
    val isFav = state.isFavorite(st.id)
    val badge = st.badgeInfo()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val now = System.currentTimeMillis()
    val trimDb = state.currentStationTrimDb()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.textPrimary
    ) {
        ApplySheetSystemBars(isDark = palette.isDark)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("正在收听", color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, "关闭", tint = palette.textSecondary)
                }
            }

            // Stylized Frequency Dial
            Spacer(Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .size(120.dp)
                    .clip(CircleShape)
                    .background(palette.amberSoft)
                    .border(2.dp, palette.amber.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (badge.isFrequency) {
                        Text(
                            text = badge.topLabel ?: "FM",
                            color = palette.amber,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = badge.mainText,
                            color = palette.textPrimary,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            fontFamily = FontFamily.Monospace
                        )
                    } else {
                        Text(
                            text = badge.mainText,
                            color = palette.amber,
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(Modifier.height(5.dp))
                    LiveWaveform(
                        isPlaying = isPlaying,
                        audioLevel = pb.audioLevel,
                        barCount = 7,
                        barWidth = 3.5.dp,
                        maxHeight = 16.dp,
                        color = palette.emerald
                    )
                }
            }

            Spacer(Modifier.height(14.dp))
            Text(st.name, color = palette.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(st.subtitle().ifBlank { st.region }, color = palette.textSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            ProtocolLatencyPill(snapshot = pb)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "已收听 ${formatDurationSec(pb.listenedSec)} · 实时响度 ${"%+.1f".format(pb.totalGainDb)} dB",
                color = palette.textSecondary,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace
            )

            Spacer(Modifier.height(18.dp))

            // Transport Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onToggleFav, modifier = Modifier.size(48.dp)) {
                    Icon(
                        imageVector = if (isFav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        contentDescription = "收藏",
                        tint = if (isFav) palette.amber else palette.textSecondary,
                        modifier = Modifier.size(28.dp)
                    )
                }
                IconButton(onClick = onPrev, modifier = Modifier.size(54.dp)) {
                    Icon(Icons.Rounded.SkipPrevious, "上一台", tint = palette.textPrimary, modifier = Modifier.size(34.dp))
                }
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(palette.amber)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (pb.isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "播放暂停",
                        tint = palette.onAccent,
                        modifier = Modifier.size(38.dp)
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(54.dp)) {
                    Icon(Icons.Rounded.SkipNext, "下一台", tint = palette.textPrimary, modifier = Modifier.size(34.dp))
                }
                val sleepMin = if (pb.sleepRemainingSec > 0) ((pb.sleepRemainingSec + 59) / 60).toInt() else 0
                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenSleep)
                        .padding(6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Rounded.Bedtime,
                        "定时",
                        tint = if (sleepMin > 0) palette.amber else palette.textSecondary,
                        modifier = Modifier.size(24.dp)
                    )
                    if (sleepMin > 0) {
                        Text("${sleepMin}m", color = palette.amber, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = palette.border)
            Spacer(Modifier.height(12.dp))

            // Per-station loudness trim
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("单台响度微调", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    text = "${"%+.0f".format(trimDb)} dB",
                    color = if (trimDb != 0f) palette.amber else palette.textSecondary,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Slider(
                value = trimDb,
                onValueChange = { onChangeStationTrimDb(st.id, it.roundToInt().toFloat()) },
                valueRange = -6f..6f,
                steps = 11
            )

            Spacer(Modifier.height(8.dp))

            // Embedded Live Route List
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("可用线路（${st.lines.size} 条）", color = palette.textPrimary, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold)
                Text("点击立即切换", color = palette.textSecondary, fontSize = 11.5.sp)
            }
            Spacer(Modifier.height(8.dp))

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                st.lines.forEachIndexed { idx, line ->
                    val selected = idx == pb.route.lineIndex
                    val health = healthProvider(line.clusterId)
                    val tripped = health.isTripped(now)
                    val badgeColor = if (line.protocol == StreamProtocol.HLS) palette.emerald else palette.amber
                    val latMs = if (selected && pb.route.latencyMs != null) pb.route.latencyMs else health.avgLatencyMs

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) palette.cardActive else palette.card)
                            .border(
                                1.5.dp,
                                if (selected) palette.amber else palette.border,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable { onSelectLine(idx) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("线路 ${idx + 1}", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                Text(
                                    text = line.protocol.badge,
                                    color = badgeColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(line.clusterLabel, color = palette.textSecondary, fontSize = 12.sp)
                                if (tripped) {
                                    Text(
                                        text = "冷却 ${(health.cooldownRemainingSec(now) + 59) / 60}分",
                                        color = palette.coral,
                                        fontSize = 10.5.sp
                                    )
                                } else if (latMs != null) {
                                    Text(
                                        text = "${latMs}ms",
                                        color = palette.emerald,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = line.url,
                                color = palette.textSecondary,
                                fontSize = 10.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (selected) {
                            Icon(Icons.Rounded.CheckCircle, "当前", tint = palette.amber, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
fun LineSwitcherDialog(
    state: RadioUiState,
    healthProvider: (String) -> ClusterCircuitBreaker.ClusterHealth,
    onSelectLine: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val st = state.playback.station ?: return
    val activeIdx = state.playback.route.lineIndex
    val now = System.currentTimeMillis()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Column {
                Text("切换线路 · ${st.name}", color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("已按实测质量与 CDN 集群去重排序", color = palette.textSecondary, fontSize = 12.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                st.lines.forEachIndexed { idx, line ->
                    val selected = idx == activeIdx
                    val health = healthProvider(line.clusterId)
                    val tripped = health.isTripped(now)
                    val badgeColor = if (line.protocol == StreamProtocol.HLS) palette.emerald else palette.amber

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (selected) palette.cardActive else palette.card)
                            .border(
                                1.5.dp,
                                if (selected) palette.amber else palette.border,
                                RoundedCornerShape(14.dp)
                            )
                            .clickable {
                                onSelectLine(idx)
                                onDismiss()
                            }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text("线路 ${idx + 1}", color = palette.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    text = line.protocol.badge,
                                    color = badgeColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Text(line.clusterLabel, color = palette.textSecondary, fontSize = 12.sp)
                                if (tripped) {
                                    Text(
                                        text = "熔断冷却 ${(health.cooldownRemainingSec(now) + 59) / 60}分",
                                        color = palette.coral,
                                        fontSize = 10.5.sp
                                    )
                                } else if (health.avgLatencyMs != null) {
                                    Text(
                                        text = "${health.avgLatencyMs}ms",
                                        color = palette.emerald,
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = line.url,
                                color = palette.textSecondary,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                        if (selected) {
                            Icon(Icons.Rounded.CheckCircle, "当前", tint = palette.amber, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = palette.amber) }
        }
    )
}

@Composable
fun SleepTimerDialog(
    remainingSec: Long,
    onPickMinutes: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val presets = listOf(15, 30, 45, 60, 90, 120)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Column {
                Text("定时关闭（柔和淡出）", color = palette.textPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text(
                    text = if (remainingSec > 0) "剩余 ${formatDurationSec(remainingSec)} · 结束前 5 秒线性淡出"
                    else "结束前 5 秒线性降低音量后暂停",
                    color = palette.textSecondary,
                    fontSize = 12.sp
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.chunked(3).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        row.forEach { mins ->
                            OutlinedButton(
                                onClick = {
                                    onPickMinutes(mins)
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text("${mins}分", color = palette.textPrimary, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (remainingSec > 0) {
                TextButton(onClick = { onPickMinutes(0); onDismiss() }) {
                    Text("取消定时", color = palette.coral)
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭", color = palette.textSecondary) }
        }
    )
}

@Composable
fun AddCustomStationDialog(
    onAdd: (name: String, url: String, freq: String, category: String) -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var freq by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("添加自定义电台", color = palette.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("电台名称") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it; error = null },
                    label = { Text("直播流地址 (HLS .m3u8 / MP3 / AAC)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = freq,
                    onValueChange = { freq = it },
                    label = { Text("频率（可选，如 FM 96.2）") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (error != null) {
                    Text(error!!, color = palette.coral, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val u = url.trim()
                    if (name.isBlank()) error = "请输入电台名称"
                    else if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) error = "请输入有效 http/https 地址"
                    else {
                        onAdd(name.trim(), u, freq.trim(), "综合")
                        onDismiss()
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent)
            ) { Text("保存并播放", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消", color = palette.textSecondary) }
        }
    )
}

@Composable
fun SettingsAndDiagDialog(
    state: RadioUiState,
    onSetTheme: (ThemeMode) -> Unit,
    onSetAccentStyle: (AccentStyle) -> Unit,
    onSetCarMode: (CarModeOption) -> Unit,
    onSetDynEq: (Boolean) -> Unit,
    onSetDynEqOffset: (Float) -> Unit,
    onSetAutoResumeOnStart: (Boolean) -> Unit,
    onSetKeepScreenOnInCar: (Boolean) -> Unit,
    onSetLargeAudioBuffer: (Boolean) -> Unit,
    onExportDiag: () -> Unit,
    onShareDiag: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val prefs = state.prefs
    var showLogs by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = {
            Column {
                Text("设置与播放诊断", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("心遇电台 v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) · Media3 + OkHttp 5", color = palette.textSecondary, fontSize = 12.sp)
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Theme selector
                Text("外观主题", color = palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(ThemeMode.DARK to "深夜", ThemeMode.LIGHT to "日间", ThemeMode.SYSTEM to "跟随系统").forEach { (m, l) ->
                        val active = prefs.themeMode == m
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) palette.amberSoft else palette.card)
                                .border(1.dp, if (active) palette.amber else palette.border, RoundedCornerShape(10.dp))
                                .clickable { onSetTheme(m) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(l, color = if (active) palette.amber else palette.textPrimary, fontSize = 12.5.sp)
                        }
                    }
                }

                // Accent color style selector (4 curated styles, Frost Indigo default)
                Text("主题配色", color = palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AccentStyle.entries.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { style ->
                                val active = prefs.accentStyle == style
                                val swatch = accentPreviewColor(style, palette.isDark)
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(if (active) palette.accentSoft else palette.card)
                                        .border(1.dp, if (active) palette.accent else palette.border, RoundedCornerShape(10.dp))
                                        .clickable { onSetAccentStyle(style) }
                                        .padding(horizontal = 10.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(12.dp)
                                            .clip(CircleShape)
                                            .background(swatch)
                                    )
                                    Column {
                                        Text(
                                            text = style.label,
                                            color = if (active) palette.accent else palette.textPrimary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                                        )
                                        Text(
                                            text = style.tagline,
                                            color = palette.textDim,
                                            fontSize = 10.sp
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Car mode selector
                Text("车机 / 驾驶仪表盘模式", color = palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(CarModeOption.AUTO to "自动适配", CarModeOption.ON to "强制开启", CarModeOption.OFF to "关闭").forEach { (opt, l) ->
                        val active = prefs.carModeOption == opt
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) palette.amberSoft else palette.card)
                                .border(1.dp, if (active) palette.amber else palette.border, RoundedCornerShape(10.dp))
                                .clickable { onSetCarMode(opt) }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(l, color = if (active) palette.amber else palette.textPrimary, fontSize = 12.5.sp)
                        }
                    }
                }

                // New high-value toggles for Car & Phone
                SettingSwitchRow(
                    title = "启动时自动续播上次电台",
                    subtitle = "车机通电启动或打开 App 自动秒播上次收听台",
                    checked = prefs.autoResumeOnStart,
                    onCheckedChange = onSetAutoResumeOnStart
                )

                SettingSwitchRow(
                    title = "驾驶模式屏幕常亮",
                    subtitle = "开启车机/驾驶模式时阻止屏幕自动熄灭",
                    checked = prefs.keepScreenOnInCar,
                    onCheckedChange = onSetKeepScreenOnInCar
                )

                SettingSwitchRow(
                    title = "增大音频硬件缓冲",
                    subtitle = "拉大 AudioTrack 缓冲抗冷启/休眠唤醒卡顿（非车机也可用）",
                    checked = prefs.largeAudioBuffer,
                    onCheckedChange = onSetLargeAudioBuffer
                )

                // Dynamic Loudness EQ
                SettingSwitchRow(
                    title = "动态响度均衡",
                    subtitle = "自动拉平各台音量差异，并记住每台响度",
                    checked = prefs.dynEqEnabled,
                    onCheckedChange = onSetDynEq
                )

                if (prefs.dynEqEnabled) {
                    Column {
                        Text(
                            text = "全局增益微调：${"%+.0f".format(prefs.dynEqOffsetDb)} dB",
                            color = palette.textSecondary,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Slider(
                            value = prefs.dynEqOffsetDb,
                            onValueChange = onSetDynEqOffset,
                            valueRange = -12f..6f,
                            steps = 17
                        )
                    }
                }

                // Diagnostics Export
                Text("报告含设备、网络和收听记录。分享前请检查，Android 10 起另存到下载目录。", color = palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onExportDiag, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.FileDownload, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("导出日志", fontSize = 12.sp)
                    }
                    OutlinedButton(onClick = onShareDiag, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("分享诊断", fontSize = 12.sp)
                    }
                }

                TextButton(onClick = { showLogs = !showLogs }) {
                    Text(if (showLogs) "收起实时日志" else "展开查看最近日志", color = palette.amber, fontSize = 12.5.sp)
                }

                if (showLogs) {
                    Text(
                        text = DiagLogger.recentText(80).ifBlank { "(暂无日志)" },
                        color = palette.textSecondary,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 14.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.bg)
                            .padding(8.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成", color = palette.amber) }
        }
    )
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = palette.textSecondary, fontSize = 11.5.sp)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
