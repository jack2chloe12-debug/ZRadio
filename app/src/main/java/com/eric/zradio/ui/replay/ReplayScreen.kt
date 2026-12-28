package com.eric.zradio.ui.replay

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.zradio.replay.ReplayEpisode
import com.eric.zradio.replay.ReplayPlatform
import com.eric.zradio.replay.ReplayPlaybackState
import com.eric.zradio.replay.ReplayPlaybackStatus
import com.eric.zradio.replay.ReplayStation
import com.eric.zradio.replay.ReplayUiState
import com.eric.zradio.ui.theme.LocalRadioPalette
import java.util.Locale

/**
 * 实验分支的「节目回放」页：上方选平台与电台，下方选已结束的节目，底部为独立回放播放条。
 * 宽屏（车机/横屏）两栏，窄屏（手机竖屏）为横向电台条 + 节目列表。
 */
@Composable
fun ReplayScreen(
    state: ReplayUiState,
    playback: ReplayPlaybackState,
    onBack: () -> Unit,
    onSelectPlatform: (ReplayPlatform) -> Unit,
    onQueryChange: (String) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    onSelectStation: (ReplayStation) -> Unit,
    onPlayEpisode: (ReplayEpisode) -> Unit,
    onTogglePlayback: () -> Unit,
    onSeek: (Long) -> Unit
) {
    val palette = LocalRadioPalette.current
    val wideLayout = LocalConfiguration.current.screenWidthDp >= 720
    BackHandler(onBack = onBack)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.bg, palette.surface)))
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            ReplayTopBar(state = state, onBack = onBack, onRefresh = onRefresh)
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (wideLayout) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        Column(
                            modifier = Modifier
                                .width(310.dp)
                                .fillMaxHeight()
                                .padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 4.dp)
                        ) {
                            PlatformSwitcher(state.platform, onSelectPlatform)
                            Spacer(Modifier.height(8.dp))
                            SearchField(state.query, onQueryChange)
                            Spacer(Modifier.height(10.dp))
                            StationDirectory(
                                state = state,
                                onSelectStation = onSelectStation,
                                onRefresh = onRefresh,
                                onLoadMore = onLoadMore,
                                modifier = Modifier.weight(1f).fillMaxWidth()
                            )
                        }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(palette.border))
                        EpisodePane(
                            state = state,
                            playback = playback,
                            onSelectStation = onSelectStation,
                            onRefresh = onRefresh,
                            onPlayEpisode = onPlayEpisode,
                            onTogglePlayback = onTogglePlayback,
                            modifier = Modifier.weight(1f).fillMaxHeight().padding(start = 18.dp, end = 16.dp, top = 6.dp, bottom = 4.dp)
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Column(modifier = Modifier.padding(horizontal = 16.dp).padding(top = 4.dp)) {
                            PlatformSwitcher(state.platform, onSelectPlatform)
                            Spacer(Modifier.height(8.dp))
                            SearchField(state.query, onQueryChange)
                        }
                        Spacer(Modifier.height(8.dp))
                        PhoneStationArea(state, onSelectStation, onRefresh, onLoadMore)
                        Spacer(Modifier.height(4.dp))
                        EpisodePane(
                            state = state,
                            playback = playback,
                            onSelectStation = onSelectStation,
                            onRefresh = onRefresh,
                            onPlayEpisode = onPlayEpisode,
                            onTogglePlayback = onTogglePlayback,
                            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp)
                        )
                    }
                }
            }
            if (playback.status != ReplayPlaybackStatus.IDLE) {
                ReplayPlayerBar(playback, onTogglePlayback, onSeek, compact = wideLayout)
            }
        }
    }
}

@Composable
private fun ReplayTopBar(state: ReplayUiState, onBack: () -> Unit, onRefresh: () -> Unit) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 10.dp, top = 4.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回直播", tint = palette.textPrimary, modifier = Modifier.size(23.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text("节目回放", color = palette.textPrimary, fontSize = 21.sp, fontWeight = FontWeight.Bold)
            Text("喜马拉雅 / 蜻蜓FM · 第三方源站", color = palette.textSecondary, fontSize = 11.5.sp, maxLines = 1)
        }
        Box(
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(palette.accentSoft).padding(horizontal = 9.dp, vertical = 4.dp)
        ) {
            Text("实验功能", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.width(4.dp))
        IconButton(onClick = onRefresh, enabled = !state.stationsLoading, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Rounded.Refresh,
                contentDescription = "刷新当前平台",
                tint = if (state.stationsLoading) palette.textDim else palette.textSecondary,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun PlatformSwitcher(selected: ReplayPlatform, onSelect: (ReplayPlatform) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalRadioPalette.current
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(palette.well).padding(4.dp)) {
        ReplayPlatform.entries.forEach { platform ->
            val active = platform == selected
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (active) palette.accent else Color.Transparent)
                    .clickable { onSelect(platform) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    platform.label,
                    color = if (active) palette.onAccent else palette.textSecondary,
                    fontSize = 14.sp,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                )
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onValueChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(palette.well)
            .border(1.dp, palette.border, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Search, contentDescription = null, tint = palette.textDim, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = palette.textPrimary, fontSize = 14.sp),
            cursorBrush = SolidColor(palette.accent),
            modifier = Modifier.weight(1f),
            decorationBox = { inner ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) {
                        Text("搜索电台名称、分类或地区", color = palette.textDim, fontSize = 14.sp, maxLines = 1)
                    }
                    inner()
                }
            }
        )
        if (value.isNotEmpty()) {
            Spacer(Modifier.width(6.dp))
            Icon(
                Icons.Rounded.Close,
                contentDescription = "清空搜索",
                tint = palette.textSecondary,
                modifier = Modifier.size(18.dp).clickable { onValueChange("") }
            )
        }
    }
}

@Composable
private fun StationDirectory(
    state: ReplayUiState,
    onSelectStation: (ReplayStation) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    when {
        state.stationsLoading && state.stations.isEmpty() -> LoadingBlock(modifier, "正在获取${state.platform.label}电台…")
        state.stationsError != null && state.stations.isEmpty() -> ErrorBlock(modifier, state.stationsError, onRefresh)
        state.visibleStations.isEmpty() -> Box(modifier, contentAlignment = Alignment.Center) {
            Text(if (state.stations.isEmpty()) "暂无可用电台" else "没有匹配的电台", color = palette.textSecondary, fontSize = 14.sp)
        }
        else -> LazyColumn(
            modifier = modifier,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 10.dp)
        ) {
            items(state.visibleStations, key = { it.key }) { station ->
                StationRowCard(station, station.key == state.selectedStation?.key) { onSelectStation(station) }
            }
            if (state.stationsError != null) {
                item(key = "stations-error") { ErrorRetryRow(state.stationsError, onRefresh) }
            }
            if (state.canLoadMore) {
                item(key = "load-more") { LoadMoreRow(state.loadingMore, onLoadMore) }
            }
        }
    }
}

@Composable
private fun PhoneStationArea(
    state: ReplayUiState,
    onSelectStation: (ReplayStation) -> Unit,
    onRefresh: () -> Unit,
    onLoadMore: () -> Unit
) {
    val palette = LocalRadioPalette.current
    when {
        state.stationsLoading && state.stations.isEmpty() -> Row(
            modifier = Modifier.fillMaxWidth().height(84.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CircularProgressIndicator(color = palette.accent, strokeWidth = 3.dp, modifier = Modifier.size(24.dp))
            Spacer(Modifier.width(10.dp))
            Text("正在获取${state.platform.label}电台…", color = palette.textSecondary, fontSize = 14.sp)
        }
        state.stationsError != null && state.stations.isEmpty() -> Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(state.stationsError, color = palette.coral, fontSize = 13.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(8.dp))
            ReplayButton("重试", onRefresh)
        }
        else -> Column(modifier = Modifier.fillMaxWidth()) {
            if (state.visibleStations.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().height(78.dp), contentAlignment = Alignment.Center) {
                    Text(if (state.stations.isEmpty()) "暂无可用电台" else "没有匹配的电台", color = palette.textSecondary, fontSize = 14.sp)
                }
            } else {
                LazyRow(
                    modifier = Modifier.fillMaxWidth().height(86.dp),
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(state.visibleStations, key = { it.key }) { station ->
                        StationChip(station, station.key == state.selectedStation?.key) { onSelectStation(station) }
                    }
                }
            }
            if (state.stationsError != null) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { ErrorRetryRow(state.stationsError, onRefresh) }
            }
            if (state.canLoadMore) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) { LoadMoreRow(state.loadingMore, onLoadMore) }
            }
        }
    }
}

@Composable
private fun StationRowCard(station: ReplayStation, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) palette.accentSoft else palette.card)
            .border(1.dp, if (selected) palette.accent.copy(alpha = 0.55f) else palette.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(if (selected) palette.accent else palette.chipBg),
            contentAlignment = Alignment.Center
        ) {
            Text(station.initial, color = if (selected) palette.onAccent else palette.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                station.name,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (station.subtitle.isNotEmpty()) {
                Text(station.subtitle, color = palette.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (selected) {
            Spacer(Modifier.width(6.dp))
            Box(Modifier.size(8.dp).clip(CircleShape).background(palette.accent))
        }
    }
}

@Composable
private fun StationChip(station: ReplayStation, selected: Boolean, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Column(
        modifier = Modifier
            .width(152.dp)
            .height(78.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) palette.accentSoft else palette.card)
            .border(1.dp, if (selected) palette.accent.copy(alpha = 0.55f) else palette.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier.size(26.dp).clip(RoundedCornerShape(8.dp)).background(if (selected) palette.accent else palette.chipBg),
                contentAlignment = Alignment.Center
            ) {
                Text(station.initial, color = if (selected) palette.onAccent else palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(6.dp))
            Text(
                station.name,
                color = palette.textPrimary,
                fontSize = 13.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            station.subtitle.ifBlank { station.platform.label },
            color = palette.textSecondary,
            fontSize = 11.5.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LoadMoreRow(loadingMore: Boolean, onLoadMore: () -> Unit) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(enabled = !loadingMore) { onLoadMore() }.padding(vertical = 9.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (loadingMore) {
            CircularProgressIndicator(color = palette.accent, strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(8.dp))
            Text("正在加载更多…", color = palette.textSecondary, fontSize = 13.sp)
        } else {
            Text("加载更多电台", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ErrorRetryRow(message: String, onRetry: () -> Unit) {
    val palette = LocalRadioPalette.current
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
        Text(message, color = palette.coral, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Spacer(Modifier.width(8.dp))
        Text("重试", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onRetry() }.padding(horizontal = 6.dp, vertical = 3.dp))
    }
}

@Composable
private fun EpisodePane(
    state: ReplayUiState,
    playback: ReplayPlaybackState,
    onSelectStation: (ReplayStation) -> Unit,
    onRefresh: () -> Unit,
    onPlayEpisode: (ReplayEpisode) -> Unit,
    onTogglePlayback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    Column(modifier = modifier) {
        val station = state.selectedStation
        if (station != null) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(palette.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Text(station.initial, color = palette.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(station.name, color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOf(station.platform.label, station.subtitle).filter { it.isNotBlank() }.distinct().joinToString(" · ") + " · 仅显示已结束节目",
                        color = palette.textSecondary,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
            when {
                station == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("选择电台后查看回放", color = palette.textSecondary, fontSize = 14.sp)
                }
                state.episodesLoading -> Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    CircularProgressIndicator(color = palette.accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("正在获取节目单…", color = palette.textSecondary, fontSize = 14.sp)
                }
                state.episodesError != null -> Column(
                    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(state.episodesError, color = palette.coral, fontSize = 14.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    ReplayButton("重试") { onSelectStation(station) }
                }
                state.episodes.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("暂无回放", color = palette.textSecondary, fontSize = 14.sp)
                }
                else -> EpisodesList(state.episodes, playback, onPlayEpisode, onTogglePlayback, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
internal fun EpisodesList(
    episodes: List<ReplayEpisode>,
    playback: ReplayPlaybackState,
    onPlayEpisode: (ReplayEpisode) -> Unit,
    onTogglePlayback: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    val dayCounts = remember(episodes) { episodes.groupingBy { it.dayLabel }.eachCount() }
    var selectedDay by remember(episodes.firstOrNull()?.stationKey) {
        mutableStateOf(if ((dayCounts["今天"] ?: 0) > 0 || (dayCounts["昨天"] ?: 0) == 0) "今天" else "昨天")
    }
    val playingDay = episodes.firstOrNull { it.key == playback.episodeKey }?.dayLabel
    val shown = remember(episodes, selectedDay) { episodes.filter { it.dayLabel == selectedDay }.sortedByDescending { it.startMs } }
    Column(modifier = modifier) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("今天", "昨天").forEach { day ->
                val active = selectedDay == day
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (active) palette.accentSoft else palette.card)
                        .border(1.dp, if (active) palette.accent.copy(alpha = 0.7f) else palette.border, RoundedCornerShape(14.dp))
                        .clickable { selectedDay = day }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(day, color = if (active) palette.accent else palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(5.dp))
                    Text("${dayCounts[day] ?: 0} 段", color = if (active) palette.accent else palette.textSecondary, fontSize = 12.sp)
                    if (playingDay == day) {
                        Spacer(Modifier.weight(1f))
                        Box(Modifier.size(6.dp).clip(CircleShape).background(palette.accent))
                        Spacer(Modifier.width(4.dp))
                        Text("回放中", color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (shown.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("${selectedDay}暂无可回放的已结束节目", color = palette.textSecondary, fontSize = 13.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(shown, key = { it.key }) { episode ->
                    val isCurrent = playback.episodeKey == episode.key
                    EpisodeRow(
                        episode = episode,
                        playback = playback,
                        isCurrent = isCurrent,
                        onClick = { if (isCurrent) onTogglePlayback() else onPlayEpisode(episode) }
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeRow(episode: ReplayEpisode, playback: ReplayPlaybackState, isCurrent: Boolean, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    val icon: ImageVector = when {
        !isCurrent -> Icons.Rounded.PlayArrow
        playback.status == ReplayPlaybackStatus.PLAYING || playback.status == ReplayPlaybackStatus.BUFFERING -> Icons.Rounded.Pause
        playback.status == ReplayPlaybackStatus.ENDED || playback.status == ReplayPlaybackStatus.ERROR -> Icons.Rounded.Replay
        else -> Icons.Rounded.PlayArrow
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent) palette.accentSoft else palette.card)
            .border(1.dp, if (isCurrent) palette.accent.copy(alpha = 0.5f) else palette.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.size(38.dp).clip(CircleShape).background(if (isCurrent) palette.accent else palette.chipBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = if (isCurrent) palette.onAccent else palette.accent, modifier = Modifier.size(21.dp))
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                episode.title,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                episode.timeLabel + " · " + formatClock(episode.durationMs),
                color = palette.textSecondary,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (isCurrent) {
            Spacer(Modifier.width(8.dp))
            val (label, tint) = when (playback.status) {
                ReplayPlaybackStatus.PLAYING -> "播放中" to palette.accent
                ReplayPlaybackStatus.BUFFERING -> "缓冲中" to palette.accent
                ReplayPlaybackStatus.PAUSED -> "已暂停" to palette.textSecondary
                ReplayPlaybackStatus.ENDED -> "已播完" to palette.textSecondary
                ReplayPlaybackStatus.ERROR -> "失败" to palette.coral
                ReplayPlaybackStatus.IDLE -> "" to palette.textSecondary
            }
            Text(label, color = tint, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ReplayPlayerBar(playback: ReplayPlaybackState, onToggle: () -> Unit, onSeek: (Long) -> Unit, compact: Boolean = false) {
    val palette = LocalRadioPalette.current
    var dragFraction by remember(playback.episodeKey) { mutableStateOf<Float?>(null) }
    val duration = playback.durationMs
    val fraction = dragFraction ?: if (duration > 0L) (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
    val shownPosition = if (dragFraction != null && duration > 0L) ((dragFraction ?: 0f) * duration).toLong() else playback.positionMs
    val isError = playback.status == ReplayPlaybackStatus.ERROR
    val meta = listOf(playback.dayLabel, playback.timeLabel).filter { it.isNotBlank() }.joinToString(" ")
    val metaSuffix = if (meta.isBlank()) "" else " · $meta"
    val statusLine = when (playback.status) {
        ReplayPlaybackStatus.BUFFERING -> "正在回放 · 缓冲中…"
        ReplayPlaybackStatus.PLAYING -> "正在回放 · ${playback.stationName.ifBlank { "第三方电台" }}$metaSuffix"
        ReplayPlaybackStatus.PAUSED -> "回放已暂停 · ${playback.stationName.ifBlank { "第三方电台" }}$metaSuffix"
        ReplayPlaybackStatus.ENDED -> "回放结束 · ${playback.stationName.ifBlank { "第三方电台" }}$metaSuffix"
        ReplayPlaybackStatus.ERROR -> playback.error ?: "播放失败"
        ReplayPlaybackStatus.IDLE -> ""
    }
    val toggleIcon: ImageVector = if (playback.status == ReplayPlaybackStatus.PLAYING || playback.status == ReplayPlaybackStatus.BUFFERING) Icons.Rounded.Pause else if (playback.status == ReplayPlaybackStatus.ENDED || playback.status == ReplayPlaybackStatus.ERROR) Icons.Rounded.Replay else Icons.Rounded.PlayArrow
    val toggleDesc = if (playback.status == ReplayPlaybackStatus.PLAYING || playback.status == ReplayPlaybackStatus.BUFFERING) "暂停回放" else "播放回放"
    val sliderColors = SliderDefaults.colors(
        thumbColor = palette.accent,
        activeTrackColor = palette.accent,
        inactiveTrackColor = palette.border,
        disabledThumbColor = palette.textDim,
        disabledActiveTrackColor = palette.textDim.copy(alpha = 0.45f),
        disabledInactiveTrackColor = palette.border
    )
    val barShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(barShape)
            .background(palette.card)
            .border(1.dp, palette.border, barShape)
            .padding(top = if (compact) 0.dp else 10.dp)
    ) {
        if (compact) {
            // 车机/横屏：单行紧凑播放条，给两栏目录留出高度。
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(if (isError) palette.coral.copy(alpha = 0.16f) else palette.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = if (isError) palette.coral else palette.accent, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(9.dp))
                Column(modifier = Modifier.width(196.dp)) {
                    Text("回放 · ${playback.title}", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(statusLine, color = if (isError) palette.coral else palette.textSecondary, fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(6.dp))
                Text(formatClock(shownPosition), color = palette.textSecondary, fontSize = 11.sp, modifier = Modifier.width(48.dp), textAlign = TextAlign.End)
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
                    colors = sliderColors,
                    modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
                )
                Text(formatClock(duration), color = palette.textSecondary, fontSize = 11.sp, modifier = Modifier.width(48.dp))
                Spacer(Modifier.width(6.dp))
                IconButton(onClick = onToggle, modifier = Modifier.size(42.dp).clip(CircleShape).background(palette.accent)) {
                    Icon(toggleIcon, contentDescription = toggleDesc, tint = palette.onAccent, modifier = Modifier.size(24.dp))
                }
            }
        } else {
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(if (isError) palette.coral.copy(alpha = 0.16f) else palette.accentSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, tint = if (isError) palette.coral else palette.accent, modifier = Modifier.size(23.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("回放 · ${playback.title}", color = palette.textPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(2.dp))
                    Text(statusLine, color = if (isError) palette.coral else palette.textSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(8.dp))
                IconButton(onClick = onToggle, modifier = Modifier.size(46.dp).clip(CircleShape).background(palette.accent)) {
                    Icon(toggleIcon, contentDescription = toggleDesc, tint = palette.onAccent, modifier = Modifier.size(26.dp))
                }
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
                colors = sliderColors,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp)
            )
            Row(modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp).padding(bottom = 10.dp)) {
                Text(formatClock(shownPosition), color = palette.textSecondary, fontSize = 11.sp)
                Spacer(Modifier.weight(1f))
                Text(formatClock(duration), color = palette.textSecondary, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun ReplayButton(text: String, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(containerColor = palette.accent, contentColor = palette.onAccent),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp)
    ) {
        Text(text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun LoadingBlock(modifier: Modifier = Modifier, text: String) {
    val palette = LocalRadioPalette.current
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(color = palette.accent, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(10.dp))
        Text(text, color = palette.textSecondary, fontSize = 14.sp)
    }
}

@Composable
private fun ErrorBlock(modifier: Modifier = Modifier, message: String, onRetry: () -> Unit) {
    val palette = LocalRadioPalette.current
    Column(modifier = modifier.padding(horizontal = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(message, color = palette.coral, fontSize = 14.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(10.dp))
        ReplayButton("重试", onRetry)
    }
}

private fun formatClock(ms: Long): String {
    val totalSec = (ms.coerceAtLeast(0L) / 1000L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) String.format(Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(Locale.ROOT, "%d:%02d", m, s)
}
