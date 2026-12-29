package com.eric.zradio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Forward5
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Replay5
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.Station
import com.eric.zradio.model.StationTab
import com.eric.zradio.replay.ReplayPlaybackState
import com.eric.zradio.replay.ReplayPlaybackStatus
import com.eric.zradio.ui.RadioUiState
import com.eric.zradio.ui.RadioViewModel
import com.eric.zradio.ui.theme.LocalRadioPalette

/**
 * 心遇电台 · 车机横屏黄金两栏（方案 A：精密调频标尺 + 1mm 哑光微浮层 + 全功能一级直达）
 * - 左 40% 主驾控台：离左舵主驾最近，放超大三键播控、可点线路状态胶囊、大号频率+调频标尺、4 枚零框直达工具；
 * - 右 60% 选台工作区：无框主标签 + 清晰文字轻键（昼夜/手机版）+ 语境工具条（收藏排序&仅收藏切台 / 全部搜索&快筛 / 自定义添加）+ 单行大字电台列表。
 */
@Composable
fun CarLayout(
    state: RadioUiState,
    onSelectTab: (StationTab) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onPlayStation: (Station) -> Unit,
    onToggleFavorite: (Station) -> Unit,
    onToggleReorderMode: () -> Unit,
    onMoveFavoriteUp: (Int) -> Unit,
    onMoveFavoriteDown: (Int) -> Unit,
    onPinFavoriteToTop: (Int) -> Unit,
    onToggleCycleFavoritesOnly: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onOpenLines: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenReplay: () -> Unit,
    replayStationIds: Set<Int>,
    onOpenStationReplay: (Station) -> Unit,
    onOpenNextProgram: () -> Unit,
    onOpenAddCustom: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitCarMode: () -> Unit,
    onCycleTheme: () -> Unit,
    onReplaySeek: (Long) -> Unit = {},
    onExitReplay: () -> Unit = {}
) {
    val palette = LocalRadioPalette.current
    val replayPlayback = state.replayPlayback
    if (replayPlayback.isEngaged) {
        CarReplayStage(replayPlayback, onTogglePlayPause, onReplaySeek, onExitReplay, onOpenSleep)
        return
    }
    val pb = state.playback
    val cur = pb.station
    val isPlaying = pb.status is PlaybackStatus.Playing
    val curBadge = cur?.badgeInfo()
    val listState = rememberLazyListState()
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val releaseSearchFocus = {
        focusManager.clearFocus()
        keyboardController?.hide()
    }
    val carVisibleIds = androidx.compose.runtime.remember(state.visibleStations) { state.visibleStations.map { it.id } }
    StationSequentialSkipFollowEffect(
        listState = listState,
        displayedIds = carVisibleIds,
        playingId = cur?.id,
        selectedTab = state.selectedTab,
        cycleFavoritesOnly = state.prefs.cycleFavoritesOnly,
        favoriteIds = state.prefs.favorites,
        isReorderMode = state.reorderFavoritesMode,
        searchQuery = state.searchQuery,
        onSelectTab = onSelectTab,
        onClearSearch = { onSearchChange("") }
    )

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.bg, palette.bgBottom)))
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
            .padding(14.dp)
    ) {
        val stageWeight = if (maxWidth >= 900.dp) 0.40f else 0.44f
        val carTabs = listOf(
            StationTab.FAVORITES,
            StationTab.RECENT,
            StationTab.ALL,
            StationTab.MAINLAND,
            StationTab.HKMO,
            StationTab.TAIWAN,
            StationTab.CUSTOM
        )

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ==================== LEFT 40%: PRIMARY DRIVING STAGE ====================
            Column(
                modifier = Modifier
                    .weight(stageWeight)
                    .fillMaxHeight()
                    .microSurface(
                        topColor = palette.card,
                        bottomColor = palette.cardBottom,
                        borderColor = palette.border,
                        topHighlight = palette.rimTop,
                        cornerRadius = 20.dp
                    )
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top row: Brand mark + clickable line-status pill (status IS the line switcher)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        BrandTunerMark(size = 24.dp)
                        Text(
                            text = "心遇电台",
                            color = palette.textPrimary,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    ProtocolLatencyPill(
                        snapshot = pb,
                        onClick = if (cur != null) onOpenLines else null
                    )
                }

                // Hero center: Frequency + Station Name + Next Program Pill + Precision Tuner Scale
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    if (curBadge != null && curBadge.isFrequency) {
                        Row(
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = curBadge.topLabel ?: "FM",
                                color = palette.accent,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.padding(bottom = 7.dp)
                            )
                            Text(
                                text = curBadge.mainText,
                                color = palette.textPrimary,
                                fontSize = 44.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 46.sp,
                                maxLines = 1
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                    }

                    AutoFitText(
                        text = cur?.name ?: "选择右侧电台开始收听",
                        color = palette.textPrimary,
                        fontSize = if (curBadge?.isFrequency == true) 22.sp else 26.sp,
                        minFontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        fillWidth = true
                    )

                    val nextProg = state.nextProgram
                    if (nextProg != null) {
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(palette.accentSoft)
                                .clickable(onClick = onOpenNextProgram)
                                .padding(horizontal = 11.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Schedule,
                                null,
                                tint = palette.accent,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "${nextProg.timeLabel} · ${nextProg.name.ifBlank { state.allStations.firstOrNull { it.id == nextProg.stationId }?.name ?: "定时节目" }}",
                                color = palette.accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    } else if (cur != null) {
                        val sub = cur.subtitle().ifBlank { cur.region }
                        if (sub.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = sub,
                                color = palette.textSecondary,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(Modifier.height(14.dp))
                    HorizontalTunerScale(
                        centerLabel = if (curBadge?.isFrequency == true) curBadge.mainText else (curBadge?.mainText ?: "LIVE"),
                        isPlaying = isPlaying,
                        audioLevel = pb.audioLevel
                    )
                }

                // Bottom zone: Primary Transport + 4 Zero-Box Direct Tools
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CarTransportButton(Icons.Rounded.SkipPrevious, "上一台", 58.dp, false, onPrev)
                        CarTransportButton(
                            icon = if (pb.isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            desc = if (pb.isActive) "暂停" else "播放",
                            size = 76.dp,
                            primary = true,
                            onClick = onTogglePlayPause
                        )
                        CarTransportButton(Icons.Rounded.SkipNext, "下一台", 58.dp, false, onNext)
                    }

                    HorizontalDivider(color = palette.border)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        val fav = cur != null && state.isFavorite(cur.id)
                        CarStageTool(
                            icon = if (fav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                            label = if (fav) "已收藏" else "收藏",
                            active = fav,
                            onClick = { cur?.let(onToggleFavorite) },
                            modifier = Modifier.weight(1f)
                        )
                        CarStageTool(
                            icon = Icons.Rounded.Schedule,
                            label = "节目单",
                            active = state.prefs.scheduleAutoEnabled,
                            onClick = onOpenSchedule,
                            modifier = Modifier.weight(1f)
                        )
                        CarStageTool(
                            icon = Icons.Rounded.History,
                            label = "回放",
                            active = false,
                            onClick = onOpenReplay,
                            modifier = Modifier.weight(1f)
                        )
                        val sleepMin = if (pb.sleepRemainingSec > 0) ((pb.sleepRemainingSec + 59) / 60).toInt() else 0
                        CarStageTool(
                            icon = Icons.Rounded.Bedtime,
                            label = if (sleepMin > 0) "${sleepMin}m" else "定时",
                            active = sleepMin > 0,
                            onClick = onOpenSleep,
                            modifier = Modifier.weight(1f)
                        )
                        CarStageTool(
                            icon = Icons.Rounded.Settings,
                            label = "设置",
                            active = false,
                            onClick = onOpenSettings,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // ==================== RIGHT 60%: STATION DIRECTORY ====================
            Column(
                modifier = Modifier
                    .weight(1f - stageWeight)
                    .fillMaxHeight()
                    .microSurface(
                        topColor = palette.surface,
                        bottomColor = palette.surfaceBottom,
                        borderColor = palette.border,
                        topHighlight = palette.rimTop,
                        cornerRadius = 20.dp
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                // Row 1: Frameless Primary Tabs + Clear Labeled Utilities (昼夜 / 手机版)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        carTabs.forEach { tab ->
                            val active = state.selectedTab == tab
                            Column(
                                modifier = Modifier
                                    .clickable { onSelectTab(tab) }
                                    .padding(vertical = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = tab.label,
                                    color = if (active) palette.textPrimary else palette.textSecondary,
                                    fontSize = 15.5.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1
                                )
                                Spacer(Modifier.height(5.dp))
                                Box(
                                    modifier = Modifier
                                        .width(20.dp)
                                        .height(2.5.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (active) palette.accent else Color.Transparent)
                                )
                            }
                        }
                    }

                    CarLabeledUtility(
                        icon = if (palette.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        label = "昼夜",
                        onClick = onCycleTheme
                    )
                    CarLabeledUtility(
                        icon = Icons.Rounded.PhoneAndroid,
                        label = "手机版",
                        onClick = onExitCarMode
                    )
                }

                HorizontalDivider(color = palette.border)
                Spacer(Modifier.height(10.dp))

                // Row 2: Context-Aware Action Bar (Zero hidden functions!)
                when (state.selectedTab) {
                    StationTab.FAVORITES -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (state.visibleStations.size > 1) {
                                val sorting = state.reorderFavoritesMode
                                CarContextChip(
                                    icon = if (sorting) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                                    label = if (sorting) "完成排序" else "排序收藏",
                                    active = sorting,
                                    onClick = onToggleReorderMode
                                )
                            }
                            CarContextChip(
                                icon = Icons.Rounded.Repeat,
                                label = if (state.prefs.cycleFavoritesOnly) "仅收藏切台 · 开" else "仅收藏切台",
                                active = state.prefs.cycleFavoritesOnly,
                                onClick = onToggleCycleFavoritesOnly
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "共 ${state.visibleStations.size} 台",
                                color = palette.textDim,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                    StationTab.CUSTOM -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CarContextChip(
                                icon = Icons.Rounded.Add,
                                label = "添加自定义直播流",
                                active = true,
                                onClick = onOpenAddCustom
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "支持 M3U8 / MP3 / AAC",
                                color = palette.textDim,
                                fontSize = 12.sp
                            )
                        }
                    }
                    StationTab.RECENT -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "最近收听 · ${state.visibleStations.size} 台",
                                color = palette.textDim,
                                fontSize = 12.5.sp
                            )
                        }
                    }
                    else -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // Always-visible compact search field
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(38.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(palette.well)
                                    .border(1.dp, palette.border, RoundedCornerShape(10.dp))
                                    .padding(horizontal = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Search, null, tint = palette.textDim, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Box(modifier = Modifier.weight(1f)) {
                                    if (state.searchQuery.isEmpty()) {
                                        Text(
                                            text = "搜台名 / 频率 / 首字母",
                                            color = palette.textDim,
                                            fontSize = 12.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    BasicTextField(
                                        value = state.searchQuery,
                                        onValueChange = onSearchChange,
                                        singleLine = true,
                                        textStyle = TextStyle(color = palette.textPrimary, fontSize = 13.5.sp),
                                        cursorBrush = SolidColor(palette.accent),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchChange("") }, modifier = Modifier.size(26.dp)) {
                                        Icon(Icons.Rounded.Close, "清空", tint = palette.textSecondary, modifier = Modifier.size(15.dp))
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                RadioViewModel.CATEGORIES.forEach { cat ->
                                    val active = state.selectedCategory == cat
                                    Box(
                                        modifier = Modifier
                                            .height(38.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (active) palette.accentSoft else palette.chipBg)
                                            .border(1.dp, if (active) Color.Transparent else palette.border, RoundedCornerShape(10.dp))
                                            .clickable { onSelectCategory(cat) }
                                            .padding(horizontal = 11.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = cat,
                                            color = if (active) palette.accent else palette.textSecondary,
                                            fontSize = 12.5.sp,
                                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Row 3: Clean Single-Line Station List (Zero heavy borders, 3dp left needle bar when active)
                if (state.visibleStations.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            text = when {
                                state.searchQuery.isNotEmpty() -> "未找到「${state.searchQuery}」"
                                state.selectedTab == StationTab.FAVORITES -> "还没有收藏电台，点星标即可置顶"
                                state.selectedTab == StationTab.CUSTOM -> "点上方「添加自定义直播流」添加电台"
                                else -> "当前分类暂无电台"
                            },
                            color = palette.textSecondary,
                            fontSize = 14.sp
                        )
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(state.visibleStations, key = { _, s -> s.id }) { index, station ->
                            val active = cur?.id == station.id
                            val badge = station.badgeInfo()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .then(
                                        if (active) {
                                            Modifier.microSurface(
                                                topColor = palette.cardActive,
                                                bottomColor = palette.cardActiveBottom,
                                                borderColor = palette.border,
                                                topHighlight = palette.rimTop,
                                                cornerRadius = 14.dp
                                            )
                                        } else {
                                            Modifier.clip(RoundedCornerShape(14.dp))
                                        }
                                    )
                                    .clickable { releaseSearchFocus(); onPlayStation(station) }
                            ) {
                                // System A left tuner needle bar on active station
                                if (active) {
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.CenterStart)
                                            .width(3.5.dp)
                                            .height(34.dp)
                                            .clip(RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp))
                                            .background(palette.accent)
                                    )
                                }

                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Unified calm monospace frequency column (zero rainbow clutter)
                                    Row(
                                        modifier = Modifier.width(68.dp),
                                        verticalAlignment = Alignment.Bottom,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        if (badge.isFrequency) {
                                            Text(
                                                text = badge.topLabel ?: "FM",
                                                color = if (active) palette.accent else palette.textDim,
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                modifier = Modifier.padding(bottom = 1.dp)
                                            )
                                            Text(
                                                text = badge.mainText,
                                                color = if (active) palette.accent else palette.textSecondary,
                                                fontSize = 14.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1
                                            )
                                        } else {
                                            Text(
                                                text = badge.mainText,
                                                color = if (active) palette.accent else palette.textSecondary,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1
                                            )
                                        }
                                    }

                                    Spacer(Modifier.width(8.dp))

                                    AutoFitText(
                                        text = station.name,
                                        color = if (active) palette.textPrimary else palette.textPrimary.copy(alpha = 0.92f),
                                        fontSize = 18.sp,
                                        minFontSize = 14.sp,
                                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                        maxLines = 2,
                                        lineHeightScale = 1.15f,
                                        modifier = Modifier.weight(1f)
                                    )

                                    if (active && isPlaying && !state.reorderFavoritesMode) {
                                        Spacer(Modifier.width(10.dp))
                                        RowTunerIndicator(isPlaying = true, audioLevel = pb.audioLevel)
                                    }

                                    if (state.reorderFavoritesMode) {
                                        Spacer(Modifier.width(6.dp))
                                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                            CarReorderBtn(Icons.Rounded.VerticalAlignTop, "置顶", index > 0) { onPinFavoriteToTop(station.id) }
                                            CarReorderBtn(Icons.Rounded.ArrowUpward, "上移", index > 0) { onMoveFavoriteUp(station.id) }
                                            CarReorderBtn(Icons.Rounded.ArrowDownward, "下移", index < state.visibleStations.lastIndex) { onMoveFavoriteDown(station.id) }
                                        }
                                    } else {
                                        if (station.id in replayStationIds) {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(CircleShape)
                                                    .clickable { releaseSearchFocus(); onOpenStationReplay(station) },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.History,
                                                    contentDescription = "听回放",
                                                    tint = palette.accent,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }
                                        Box(
                                            modifier = Modifier
                                                .size(52.dp)
                                                .clip(CircleShape)
                                                .clickable { onToggleFavorite(station) },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            val fav = state.isFavorite(station.id)
                                            Icon(
                                                imageVector = if (fav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                                contentDescription = "收藏",
                                                tint = if (fav) palette.accent else palette.textDim,
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CarLabeledUtility(icon: ImageVector, label: String, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(palette.chipBg)
            .border(1.dp, palette.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, label, tint = palette.textSecondary, modifier = Modifier.size(16.dp))
        Text(label, color = palette.textSecondary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun CarContextChip(icon: ImageVector, label: String, active: Boolean, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = Modifier
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) palette.accentSoft else palette.chipBg)
            .border(1.dp, if (active) Color.Transparent else palette.border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, null, tint = if (active) palette.accent else palette.textSecondary, modifier = Modifier.size(16.dp))
        Text(
            text = label,
            color = if (active) palette.accent else palette.textSecondary,
            fontSize = 12.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
private fun CarStageTool(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    val tint = if (active) palette.accent else palette.textSecondary
    Column(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, label, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            color = tint,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
private fun CarReorderBtn(icon: ImageVector, desc: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Box(
        modifier = Modifier
            .size(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (enabled) palette.accentSoft else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (enabled) palette.accent else palette.textDim.copy(alpha = 0.3f),
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
private fun CarTransportButton(
    icon: ImageVector,
    desc: String,
    size: Dp,
    primary: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalRadioPalette.current
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                if (primary) Brush.verticalGradient(listOf(palette.btnTop, palette.btnBottom))
                else Brush.verticalGradient(listOf(palette.surface, palette.surfaceBottom))
            )
            .border(
                1.dp,
                if (primary) palette.rimTop else palette.border,
                CircleShape
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (primary) palette.onAccent else palette.textPrimary,
            modifier = Modifier.size(if (primary) 34.dp else 26.dp)
        )
    }
}


/** Returns true only when the target row is fully inside the visible viewport (no scroll needed). */
internal fun isItemFullyVisible(
    itemOffset: Int?,
    itemSize: Int?,
    viewportStart: Int,
    viewportEnd: Int
): Boolean {
    if (itemOffset == null || itemSize == null) return false
    return itemOffset >= viewportStart && (itemOffset + itemSize) <= viewportEnd
}

/** 车机横屏的回放舞台：同样写明「回放」、节目、昨天/今天，并沿用现有播放/进度操作。 */
@Composable
private fun CarReplayStage(
    playback: ReplayPlaybackState,
    onTogglePlayPause: () -> Unit,
    onReplaySeek: (Long) -> Unit,
    onExitReplay: () -> Unit,
    onOpenSleep: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val duration = playback.durationMs
    val fraction = if (duration > 0L) (playback.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
    val active = playback.status == ReplayPlaybackStatus.PLAYING || playback.status == ReplayPlaybackStatus.BUFFERING
    val stateWord = when (playback.status) {
        ReplayPlaybackStatus.PLAYING -> "正在回放"
        ReplayPlaybackStatus.BUFFERING -> "回放缓冲中"
        ReplayPlaybackStatus.PAUSED -> "回放已暂停"
        ReplayPlaybackStatus.ENDED -> "回放已结束"
        ReplayPlaybackStatus.ERROR -> "回放失败"
        ReplayPlaybackStatus.IDLE -> ""
    }
    Box(
        modifier = Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(palette.bg, palette.bgBottom)))
            .windowInsetsPadding(WindowInsets.statusBars).navigationBarsPadding().padding(14.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxSize().microSurface(
                topColor = palette.card, bottomColor = palette.cardBottom, borderColor = palette.border,
                topHighlight = palette.rimTop, cornerRadius = 20.dp
            ).padding(horizontal = 28.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BrandTunerMark(size = 24.dp)
                    Text("心遇电台", color = palette.textPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(palette.accentSoft).padding(horizontal = 8.dp, vertical = 4.dp)) {
                        Text("回放模式", color = palette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val sleepMin = if (playback.sleepRemainingSec > 0) ((playback.sleepRemainingSec + 59) / 60).toInt() else 0
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (sleepMin > 0) palette.amberSoft else palette.card)
                            .border(1.dp, if (sleepMin > 0) palette.amber.copy(alpha = 0.55f) else palette.border, RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenSleep)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.Rounded.Bedtime, contentDescription = "定时关闭", tint = if (sleepMin > 0) palette.amber else palette.textSecondary, modifier = Modifier.size(16.dp))
                        Text(if (sleepMin > 0) "定时关闭 · ${sleepMin}m" else "定时关闭", color = if (sleepMin > 0) palette.amber else palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    Box(Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, palette.border, RoundedCornerShape(12.dp)).clickable(onClick = onExitReplay).padding(horizontal = 14.dp, vertical = 8.dp)) {
                        Text("返回直播列表", color = palette.textSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                Text("回放 · ${playback.platform?.label ?: "第三方源"}", color = palette.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(10.dp))
                AutoFitText(text = playback.title, color = palette.textPrimary, fontSize = 30.sp, minFontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, textAlign = TextAlign.Center, fillWidth = true)
                Spacer(Modifier.height(8.dp))
                Text("${playback.stationName.ifBlank { "第三方电台" }} · ${playback.dayLabel} ${playback.timeLabel}", color = palette.textSecondary, fontSize = 15.sp)
                Spacer(Modifier.height(4.dp))
                Text(stateWord, color = if (playback.status == ReplayPlaybackStatus.ERROR) palette.coral else palette.accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                if (playback.status == ReplayPlaybackStatus.ERROR) {
                    Spacer(Modifier.height(4.dp))
                    Text(playback.error ?: "播放失败", color = palette.coral, fontSize = 12.sp)
                }
            }
            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Slider(
                    value = fraction,
                    onValueChange = { if (duration > 0L) onReplaySeek((it * duration).toLong()) },
                    enabled = duration > 0L && playback.status != ReplayPlaybackStatus.ERROR,
                    valueRange = 0f..1f,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(Modifier.fillMaxWidth()) {
                    Text(formatReplayClockCar(playback.positionMs), color = palette.textSecondary, fontSize = 12.sp)
                    Spacer(Modifier.weight(1f))
                    Text(formatReplayClockCar(duration), color = palette.textSecondary, fontSize = 12.sp)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onReplaySeek((playback.positionMs - 5_000L).coerceAtLeast(0L)) }, modifier = Modifier.size(58.dp)) {
                        Icon(Icons.Rounded.Replay5, contentDescription = "快退5秒", tint = palette.textPrimary, modifier = Modifier.size(38.dp))
                    }
                    Box(Modifier.size(76.dp).clip(CircleShape).background(palette.accent).clickable(onClick = onTogglePlayPause), contentAlignment = Alignment.Center) {
                        Icon(if (active) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = if (active) "暂停回放" else "播放回放", tint = palette.onAccent, modifier = Modifier.size(38.dp))
                    }
                    IconButton(onClick = { onReplaySeek((playback.positionMs + 5_000L).coerceAtMost(duration.coerceAtLeast(0L))) }, modifier = Modifier.size(58.dp)) {
                        Icon(Icons.Rounded.Forward5, contentDescription = "快进5秒", tint = palette.textPrimary, modifier = Modifier.size(38.dp))
                    }
                }
            }
        }
    }
}

private fun formatReplayClockCar(ms: Long): String {
    val total = ms.coerceAtLeast(0L) / 1000L
    val h = total / 3600L
    val m = (total % 3600L) / 60L
    val s = total % 60L
    return if (h > 0L) String.format(java.util.Locale.ROOT, "%d:%02d:%02d", h, m, s) else String.format(java.util.Locale.ROOT, "%d:%02d", m, s)
}
