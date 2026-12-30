package com.eric.zradio.ui.replay

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.zradio.replay.ReplayEpisode
import com.eric.zradio.replay.ReplayPlatform
import com.eric.zradio.replay.ReplayPlaybackState
import com.eric.zradio.replay.ReplayPlaybackStatus
import com.eric.zradio.replay.ReplayScheduleSwitchRequest
import com.eric.zradio.replay.ReplayUiState
import com.eric.zradio.ui.theme.LocalRadioPalette
import java.util.Locale

/** 从某个 ZRadio 电台的「听回放」进入：该台的回放抽屉，沿用现有底部弹层的用法。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplayStationSheet(
    state: ReplayUiState,
    playback: ReplayPlaybackState,
    onDismiss: () -> Unit,
    onSelectPlatform: (ReplayPlatform) -> Unit,
    onRefresh: () -> Unit,
    onPlayEpisode: (ReplayEpisode) -> Unit,
    onPlayEpisodeFromStart: (ReplayEpisode) -> Unit,
    onTogglePlayback: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val station = state.selectedStation
    val resume = state.resumeEpisode
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.surface,
        contentColor = palette.textPrimary
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
                .padding(bottom = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 0.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("节目回放", color = palette.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.clip(RoundedCornerShape(8.dp)).background(palette.accentSoft).padding(horizontal = 7.dp, vertical = 3.dp)) {
                            Text("回放", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (station != null) {
                        Text(
                            listOf(station.name, station.category).filter { it.isNotBlank() }.joinToString(" · ") + " · 仅显示已结束节目",
                            color = palette.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭回放", tint = palette.textSecondary, modifier = Modifier.size(22.dp))
                }
            }

            if (state.focusedPlatforms.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("来源", color = palette.textSecondary, fontSize = 12.sp)
                    state.focusedPlatforms.forEach { platform ->
                        val active = state.platform == platform
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) palette.accent else palette.chipBg)
                                .clickable { onSelectPlatform(platform) }
                                .padding(horizontal = 10.dp, vertical = 5.dp)
                        ) {
                            Text(platform.label, color = if (active) palette.onAccent else palette.textSecondary, fontSize = 12.sp, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            state.sourceNotice?.let { notice ->
                Text(
                    notice,
                    color = palette.emerald,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 18.dp).padding(bottom = 4.dp)
                )
            }
            if (resume != null && playback.episodeKey != resume.key) {
                ReplayResumeCard(
                    episode = resume,
                    positionMs = state.resumePositionMs,
                    onContinue = { onPlayEpisode(resume) },
                    onRestart = { onPlayEpisodeFromStart(resume) }
                )
                Spacer(Modifier.height(8.dp))
            }
            when {
                state.episodesLoading -> Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("正在获取节目单…", color = palette.textSecondary, fontSize = 14.sp)
                }
                state.episodesError != null && state.episodes.isEmpty() -> Column(
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(state.episodesError, color = palette.coral, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    Box(Modifier.clip(RoundedCornerShape(14.dp)).background(palette.accent).clickable(onClick = onRefresh).padding(horizontal = 20.dp, vertical = 10.dp)) {
                        Text("重试", color = palette.onAccent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                state.episodes.isEmpty() -> Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("近两天暂无已结束的回放", color = palette.textSecondary, fontSize = 14.sp)
                }
                else -> EpisodesList(state.episodes, playback, onPlayEpisode, onTogglePlayback, Modifier.fillMaxWidth().weight(1f).padding(horizontal = 18.dp))
            }
        }
    }
}

/** 沿用现有 NowPlayingSheet 的弹层外形，专门显示「正在回放」的状态、进度与拖动。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReplayNowPlayingSheet(
    playback: ReplayPlaybackState,
    onDismiss: () -> Unit,
    onTogglePlayback: () -> Unit,
    onSeek: (Long) -> Unit,
    onSkip: (Long) -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onOpenSleep: () -> Unit,
    onStop: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var dragFraction by remember(playback.episodeKey) { mutableStateOf<Float?>(null) }
    val duration = playback.durationMs
    val fraction = dragFraction ?: if (duration > 0L) (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
    val shownPosition = if (dragFraction != null && duration > 0L) ((dragFraction ?: 0f) * duration).toLong() else playback.positionMs
    val isError = playback.status == ReplayPlaybackStatus.ERROR
    val toggleIcon = if (playback.status == ReplayPlaybackStatus.PLAYING || playback.status == ReplayPlaybackStatus.BUFFERING) Icons.Rounded.Pause else if (playback.status == ReplayPlaybackStatus.ENDED || playback.status == ReplayPlaybackStatus.ERROR) Icons.Rounded.Replay else Icons.Rounded.PlayArrow
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState, containerColor = palette.surface, contentColor = palette.textPrimary) {
        Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = palette.accent, modifier = Modifier.size(18.dp))
                    Text("正在回放", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) { Icon(Icons.Rounded.Close, contentDescription = "关闭", tint = palette.textSecondary) }
            }
            Spacer(Modifier.height(8.dp))
            Box(Modifier.size(92.dp).clip(RoundedCornerShape(28.dp)).background(if (isError) palette.coral.copy(alpha = 0.16f) else palette.accentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = if (isError) palette.coral else palette.accent, modifier = Modifier.size(42.dp))
            }
            Spacer(Modifier.height(14.dp))
            Text(playback.title, color = palette.textPrimary, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(6.dp))
            Text("${playback.stationName.ifBlank { "第三方电台" }} · ${playback.dayLabel} ${playback.timeLabel}", color = palette.textSecondary, fontSize = 13.sp)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.clip(RoundedCornerShape(8.dp)).background(palette.accentSoft).padding(horizontal = 8.dp, vertical = 3.dp)) {
                Text("回放 · ${playback.platform?.label ?: "第三方源"} · 已结束节目", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            val resumedFrom = playback.resumedFromMs
            if (resumedFrom != null && resumedFrom > 0L) {
                Spacer(Modifier.height(5.dp))
                Text("已从上次 ${formatReplayClock(resumedFrom)} 继续", color = palette.emerald, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            playback.scheduleConflictText?.let { conflict ->
                Spacer(Modifier.height(6.dp))
                Box(Modifier.clip(RoundedCornerShape(8.dp)).background(palette.amberSoft).padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Text(conflict, color = palette.amber, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Spacer(Modifier.height(14.dp))
            if (isError) {
                Text(playback.error ?: "播放失败", color = palette.coral, fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
            }
            Slider(
                value = fraction,
                onValueChange = { dragFraction = it },
                onValueChangeFinished = {
                    val f = dragFraction
                    if (f != null && duration > 0L) onSeek((f * duration).toLong())
                    dragFraction = null
                },
                enabled = duration > 0L && playback.status != ReplayPlaybackStatus.ERROR,
                valueRange = 0f..1f,
                colors = SliderDefaults.colors(thumbColor = palette.accent, activeTrackColor = palette.accent, inactiveTrackColor = palette.border),
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(formatReplayClock(shownPosition), color = palette.textSecondary, fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                Text(formatReplayClock(duration), color = palette.textSecondary, fontSize = 11.sp)
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                ReplaySkip5Button(Icons.Rounded.Replay5, "快退5秒") { onSkip(-5_000L) }
                Spacer(Modifier.width(24.dp))
                Box(Modifier.size(68.dp).clip(CircleShape).background(palette.accent).clickable(onClick = onTogglePlayback), contentAlignment = Alignment.Center) {
                    Icon(toggleIcon, contentDescription = if (playback.status == ReplayPlaybackStatus.PLAYING || playback.status == ReplayPlaybackStatus.BUFFERING) "暂停回放" else "播放回放", tint = palette.onAccent, modifier = Modifier.size(36.dp))
                }
                Spacer(Modifier.width(24.dp))
                ReplaySkip5Button(Icons.Rounded.Forward5, "快进5秒") { onSkip(5_000L) }
            }
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                ReplayQueueButton("上一段", playback.hasPreviousEpisode, onPreviousEpisode)
                ReplayQueueButton("下一段", playback.hasNextEpisode, onNextEpisode)
            }
            Spacer(Modifier.height(14.dp))
            val sleepMin = if (playback.sleepRemainingSec > 0) ((playback.sleepRemainingSec + 59) / 60).toInt() else 0
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (sleepMin > 0) palette.amberSoft else palette.card)
                    .border(1.dp, if (sleepMin > 0) palette.amber.copy(alpha = 0.55f) else palette.border, RoundedCornerShape(14.dp))
                    .clickable(onClick = onOpenSleep)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Rounded.Bedtime,
                    contentDescription = "定时关闭",
                    tint = if (sleepMin > 0) palette.amber else palette.textSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    if (sleepMin > 0) "定时关闭 · 剩余 ${sleepMin} 分钟" else "定时关闭",
                    color = if (sleepMin > 0) palette.amber else palette.textSecondary,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.clip(RoundedCornerShape(14.dp)).border(1.dp, palette.border, RoundedCornerShape(14.dp)).clickable(onClick = onStop).padding(horizontal = 18.dp, vertical = 9.dp)) {
                Text("结束回放，回到直播", color = palette.textSecondary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ReplayResumeCard(
    episode: ReplayEpisode,
    positionMs: Long,
    onContinue: () -> Unit,
    onRestart: () -> Unit
) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.accentSoft)
            .border(1.dp, palette.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("上次听到", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            Text(
                "《${episode.title}》${formatReplayClock(positionMs)}",
                color = palette.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                "${episode.dayLabel} ${episode.timeLabel} · ${episode.platform.label}",
                color = palette.textSecondary,
                fontSize = 11.sp
            )
        }
        Text(
            "从头播",
            color = palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(onClick = onRestart).padding(horizontal = 6.dp, vertical = 5.dp)
        )
        Spacer(Modifier.width(4.dp))
        Box(Modifier.clip(RoundedCornerShape(10.dp)).background(palette.accent).clickable(onClick = onContinue).padding(horizontal = 11.dp, vertical = 7.dp)) {
            Text("继续", color = palette.onAccent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun ReplayQueueButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Text(
        label,
        color = if (enabled) palette.accent else palette.textSecondary.copy(alpha = 0.35f),
        fontSize = 12.5.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 10.dp, vertical = 5.dp)
    )
}

@Composable
fun ReplayScheduleSwitchDialog(
    request: ReplayScheduleSwitchRequest,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalRadioPalette.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("回放挡住了节目单", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold) },
        text = {
            Text(
                "${request.timeLabel} 的「${request.programName}」到点时你正在回放，没有切到 ${request.stationName}。现在要切过去吗？",
                color = palette.textSecondary,
                fontSize = 13.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onConfirm) { Text("切到 ${request.stationName}", color = palette.accent, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("不用了", color = palette.textSecondary) } }
    )
}

@Composable
private fun ReplaySkip5Button(icon: ImageVector, label: String, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Column(
        modifier = Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier.size(46.dp).clip(CircleShape).background(palette.card).border(1.dp, palette.border, CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = palette.textPrimary, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(2.dp))
        Text(label, color = palette.textSecondary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun formatReplayClock(ms: Long): String {
    val totalSec = ms.coerceAtLeast(0L) / 1000L
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}
