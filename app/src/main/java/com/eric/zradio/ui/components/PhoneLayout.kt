package com.eric.zradio.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.eric.zradio.model.PlaybackSnapshot
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.Station
import com.eric.zradio.model.StationTab
import com.eric.zradio.ui.RadioUiState
import com.eric.zradio.ui.RadioViewModel
import com.eric.zradio.ui.theme.LocalRadioPalette

/**
 * Zero-overlap Phone Layout:
 * Physically partitions the screen in a Column where LazyColumn occupies Modifier.weight(1f)
 * and BottomPlayerDock sits directly beneath a crisp divider. The last station is ALWAYS
 * 100% visible and tappable with zero overlap.
 */
@Composable
fun PhoneLayout(
    state: RadioUiState,
    onSelectTab: (StationTab) -> Unit,
    onSelectCategory: (String) -> Unit,
    onSearchChange: (String) -> Unit,
    onPlayStation: (Station) -> Unit,
    onToggleFavorite: (Station) -> Unit,
    onToggleReorderMode: () -> Unit,
    onSaveFavoritesOrder: (List<Int>) -> Unit,
    onMoveFavoriteUp: (Int) -> Unit,
    onMoveFavoriteDown: (Int) -> Unit,
    onPinFavoriteToTop: (Int) -> Unit,
    onToggleCycleFavoritesOnly: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    onOpenLines: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenSchedule: () -> Unit,
    onOpenNextProgram: () -> Unit,
    onScheduleStation: (Station) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAddCustom: () -> Unit,
    onToggleCarMode: () -> Unit,
    onCycleTheme: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val playback = state.playback
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()

    val isFavoritesTab = state.selectedTab == StationTab.FAVORITES
    val canDragReorder = isFavoritesTab && state.searchQuery.isEmpty() && state.visibleStations.size > 1

    // Local working list during active drag-and-drop so swaps render at 60fps without DataStore jitter
    var workingList by remember { mutableStateOf(state.visibleStations) }
    var draggingId by remember { mutableStateOf<Int?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(state.visibleStations, draggingId) {
        if (draggingId == null) {
            workingList = state.visibleStations
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(palette.bg, palette.surface)))
            .windowInsetsPadding(WindowInsets.statusBars)
    ) {
        // 1. Compact single-row Top Bar (no duplicate status pill!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(palette.amberSoft)
                    .border(1.dp, palette.amber.copy(alpha = 0.45f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Rounded.Radio, null, tint = palette.amber, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = "ZRadio",
                color = palette.textPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${state.allStations.size} 台",
                color = palette.textSecondary,
                fontSize = 11.5.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(Modifier.weight(1f))
            SmallActionIcon(Icons.Rounded.DirectionsCar, "驾驶模式", onToggleCarMode)
            SmallActionIcon(
                if (palette.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                "切换主题",
                onCycleTheme
            )
            SmallActionIcon(Icons.Rounded.Add, "添加自定义台", onOpenAddCustom)
            SmallActionIcon(Icons.Rounded.Schedule, "节目单", onOpenSchedule, active = state.prefs.scheduleAutoEnabled)
            SmallActionIcon(Icons.Rounded.Settings, "设置与诊断", onOpenSettings)
        }

        // Failover live notice banner
        AnimatedVisibility(visible = playback.failoverNotice != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 3.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(palette.emeraldSoft)
                    .border(1.dp, palette.emerald.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.SwapHoriz, null, tint = palette.emerald, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                // v2.0.2: failover text shrinks instead of being cut with "…".
                AutoFitText(
                    text = playback.failoverNotice.orEmpty(),
                    color = palette.emerald,
                    fontSize = 12.sp,
                    minFontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 2. Search bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 5.dp)
                .height(40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(palette.surfaceElevated)
                .border(1.dp, palette.border, RoundedCornerShape(13.dp))
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Rounded.Search, null, tint = palette.textSecondary, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (state.searchQuery.isEmpty()) {
                    Text(
                        text = "搜台名 / 频率 / 首字母 (如 gzxw、zgzs)",
                        color = palette.textSecondary,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                BasicTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchChange,
                    singleLine = true,
                    textStyle = TextStyle(color = palette.textPrimary, fontSize = 14.sp),
                    cursorBrush = SolidColor(palette.amber),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (state.searchQuery.isNotEmpty()) {
                IconButton(onClick = { onSearchChange("") }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.Close, "清空", tint = palette.textSecondary, modifier = Modifier.size(16.dp))
                }
            }
        }

        // 3. Primary Tabs (★ 收藏, 最近, 全部, 大陆, 港澳, 台湾, 海外, 自定义)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StationTab.entries.forEach { tab ->
                val active = state.selectedTab == tab
                val count = state.tabCounts[tab] ?: 0
                val label = when (tab) {
                    StationTab.FAVORITES -> "★ ${tab.label} $count"
                    else -> "${tab.label} $count"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) palette.amberSoft else palette.surfaceElevated)
                        .border(
                            1.dp,
                            if (active) palette.amber.copy(alpha = 0.65f) else palette.border,
                            RoundedCornerShape(50)
                        )
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = label,
                        color = if (active) palette.amber else palette.textSecondary,
                        fontSize = 12.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // 4. Context-aware Secondary Bar:
        //    - On Favorites tab: Sort toggle + "Cycle favorites only" toggle + count/drag hint
        //    - On large library tabs: Category filter chips
        if (isFavoritesTab) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val sorting = state.reorderFavoritesMode
                ToolbarChip(
                    icon = if (sorting) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                    label = if (sorting) "完成排序" else "排序",
                    active = sorting,
                    activeColor = palette.amber,
                    onClick = onToggleReorderMode
                )
                ToolbarChip(
                    icon = Icons.Rounded.Repeat,
                    label = if (state.prefs.cycleFavoritesOnly) "仅收藏切台 · 开" else "仅收藏切台",
                    active = state.prefs.cycleFavoritesOnly,
                    activeColor = palette.emerald,
                    onClick = onToggleCycleFavoritesOnly
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (canDragReorder) "长按可拖拽" else "${state.visibleStations.size} 台",
                    color = palette.textSecondary,
                    fontSize = 11.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        } else if (state.selectedTab != StationTab.RECENT && state.selectedTab != StationTab.CUSTOM) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                RadioViewModel.CATEGORIES.forEach { cat ->
                    val active = state.selectedCategory == cat
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (active) palette.emeraldSoft else Color.Transparent)
                            .border(
                                1.dp,
                                if (active) palette.emerald.copy(alpha = 0.55f) else palette.border.copy(alpha = 0.6f),
                                RoundedCornerShape(10.dp)
                            )
                            .clickable { onSelectCategory(cat) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = cat,
                            color = if (active) palette.emerald else palette.textSecondary,
                            fontSize = 11.5.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }

        // 5. Station List — strictly bounded ABOVE BottomPlayerDock via Modifier.weight(1f)
        val displayedList = if (canDragReorder) workingList else state.visibleStations
        if (displayedList.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Rounded.Radio, null, tint = palette.textSecondary.copy(alpha = 0.4f), modifier = Modifier.size(48.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = when {
                            state.searchQuery.isNotEmpty() -> "未找到「${state.searchQuery}」"
                            state.selectedTab == StationTab.FAVORITES -> "还没有收藏电台，点星标即可置顶"
                            state.selectedTab == StationTab.RECENT -> "最近收听过的电台会出现在这里"
                            state.selectedTab == StationTab.CUSTOM -> "点右上角 ＋ 添加自定义直播流"
                            else -> "当前分类暂无电台"
                        },
                        color = palette.textSecondary,
                        fontSize = 14.sp
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .then(
                        if (canDragReorder) {
                            Modifier.pointerInput(workingList.size) {
                                detectDragGesturesAfterLongPress(
                                    onDragStart = { offset ->
                                        val hit = listState.layoutInfo.visibleItemsInfo.firstOrNull { item ->
                                            offset.y.toInt() in item.offset..(item.offset + item.size)
                                        }
                                        val idx = hit?.index
                                        if (idx != null && idx in workingList.indices) {
                                            draggingId = workingList[idx].id
                                            dragOffsetY = 0f
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        }
                                    },
                                    onDrag = { change, dragAmount ->
                                        val curId = draggingId ?: return@detectDragGesturesAfterLongPress
                                        change.consume()
                                        dragOffsetY += dragAmount.y
                                        val curIdx = workingList.indexOfFirst { it.id == curId }
                                        if (curIdx < 0) return@detectDragGesturesAfterLongPress
                                        val curInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == curIdx }
                                            ?: return@detectDragGesturesAfterLongPress
                                        val midY = curInfo.offset + curInfo.size / 2f + dragOffsetY
                                        val targetInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                            info.index != curIdx && midY.toInt() in info.offset..(info.offset + info.size)
                                        }
                                        if (targetInfo != null && targetInfo.index in workingList.indices) {
                                            val nextIdx = targetInfo.index
                                            val updated = workingList.toMutableList()
                                            val moved = updated.removeAt(curIdx)
                                            updated.add(nextIdx, moved)
                                            workingList = updated
                                            dragOffsetY += (curInfo.offset - targetInfo.offset)
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        }
                                    },
                                    onDragEnd = {
                                        if (draggingId != null) {
                                            val finalIds = workingList.map { it.id }
                                            draggingId = null
                                            dragOffsetY = 0f
                                            onSaveFavoritesOrder(finalIds)
                                        }
                                    },
                                    onDragCancel = {
                                        draggingId = null
                                        dragOffsetY = 0f
                                        workingList = state.visibleStations
                                    }
                                )
                            }
                        } else {
                            Modifier
                        }
                    ),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(displayedList, key = { _, st -> st.id }) { index, station ->
                    val isCurrent = playback.station?.id == station.id
                    val isPlaying = isCurrent && playback.status is PlaybackStatus.Playing
                    val isDragging = draggingId == station.id
                    StationRowCard(
                        station = station,
                        isCurrent = isCurrent,
                        isPlaying = isPlaying,
                        audioLevel = if (isPlaying) playback.audioLevel else 0f,
                        isFavorite = state.isFavorite(station.id),
                        reorderMode = state.reorderFavoritesMode,
                        canMoveUp = index > 0,
                        canMoveDown = index < displayedList.lastIndex,
                        isDragging = isDragging,
                        dragTranslationY = if (isDragging) dragOffsetY else 0f,
                        onClick = { onPlayStation(station) },
                        onToggleFav = { onToggleFavorite(station) },
                        onSchedule = { onScheduleStation(station) },
                        onPinTop = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPinFavoriteToTop(station.id)
                        },
                        onMoveUp = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMoveFavoriteUp(station.id)
                        },
                        onMoveDown = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onMoveFavoriteDown(station.id)
                        }
                    )
                }
            }
        }

        if (state.prefs.scheduleAutoEnabled) {
            val next = state.nextProgram
            val reminder = remember(next, state.allStations) {
                next?.let { program ->
                    val station = state.allStations.firstOrNull { it.id == program.stationId }
                    "下一个 ${program.timeLabel} · ${program.name.ifBlank { station?.name ?: "未命名电台" }}"
                } ?: "自动切换已开启 · 当前线路暂无节目"
            }
            ScheduleReminderRow(state.scheduleNotice ?: reminder, onOpenNextProgram)
        }

        // 6. Clean physical separation + Bottom Player Dock (ZERO list overlap!)
        HorizontalDivider(thickness = 1.dp, color = palette.border.copy(alpha = 0.85f))
        BottomPlayerDock(
            state = state,
            onExpand = onOpenNowPlaying,
            onTogglePlayPause = onTogglePlayPause,
            onNext = onNext,
            onPrev = onPrev,
            onOpenLines = onOpenLines,
            onOpenSleep = onOpenSleep
        )
    }
}

@Composable
private fun ToolbarChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    activeColor: Color,
    onClick: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val fg = if (active) activeColor else palette.textSecondary
    val bg = if (active) activeColor.copy(alpha = 0.16f) else palette.surfaceElevated
    val border = if (active) activeColor.copy(alpha = 0.55f) else palette.border
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(14.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 11.5.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1,
            softWrap = false
        )
    }
}

@Composable
private fun SmallActionIcon(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    active: Boolean = false
) {
    val palette = LocalRadioPalette.current
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
    ) {
        Icon(
            icon,
            desc,
            tint = if (active) palette.amber else palette.textSecondary,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun StationRowCard(
    station: Station,
    isCurrent: Boolean,
    isPlaying: Boolean,
    audioLevel: Float,
    isFavorite: Boolean,
    reorderMode: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    isDragging: Boolean,
    dragTranslationY: Float,
    onClick: () -> Unit,
    onToggleFav: () -> Unit,
    onSchedule: () -> Unit,
    onPinTop: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    val palette = LocalRadioPalette.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(if (isDragging) 2f else 0f)
            .graphicsLayer {
                translationY = dragTranslationY
                scaleX = if (isDragging) 1.02f else 1f
                scaleY = if (isDragging) 1.02f else 1f
                shadowElevation = if (isDragging) 18f else 0f
            }
            .clip(RoundedCornerShape(16.dp))
            .background(if (isCurrent || isDragging) palette.cardActive else palette.card)
            .border(
                width = if (isCurrent || isDragging) 1.5.dp else 1.dp,
                color = when {
                    isDragging -> palette.amber
                    isCurrent -> palette.amber.copy(alpha = 0.7f)
                    else -> palette.border.copy(alpha = 0.65f)
                },
                shape = RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (reorderMode) {
            Icon(
                imageVector = Icons.Rounded.DragHandle,
                contentDescription = "长按拖动",
                tint = palette.amber.copy(alpha = 0.85f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
        }

        StationBadge(
            station = station,
            isCurrent = isCurrent,
            isPlaying = isPlaying,
            audioLevel = audioLevel,
            size = 46.dp
        )

        Spacer(Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            // v2.0.2 (A): the "HLS · N线 · 广播电视台" sub-line was removed completely.
            // The station name now occupies the whole row, is a touch larger (15sp -> 17sp)
            // and never gets cut in half: it shrinks instead of ellipsizing.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AutoFitText(
                    text = station.name,
                    color = if (isCurrent) palette.amber else palette.textPrimary,
                    fontSize = 17.sp,
                    minFontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    lineHeightScale = 1.15f,
                    modifier = Modifier.weight(1f, fill = false)
                )
                // Minimal "currently on air" marker: one 4dp breathing dot right of the name.
                // Nothing else (protocol / line count / agency) is ever shown on non-current rows.
                if (isCurrent) {
                    Spacer(Modifier.width(6.dp))
                    BreathingDot(
                        color = if (isPlaying) palette.amber else palette.textSecondary,
                        size = 4.dp
                    )
                }
            }
        }

        if (reorderMode) {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ReorderIconButton(Icons.Rounded.VerticalAlignTop, "置顶", enabled = canMoveUp, onClick = onPinTop)
                ReorderIconButton(Icons.Rounded.ArrowUpward, "上移", enabled = canMoveUp, onClick = onMoveUp)
                ReorderIconButton(Icons.Rounded.ArrowDownward, "下移", enabled = canMoveDown, onClick = onMoveDown)
            }
        } else {
            IconButton(onClick = onToggleFav, modifier = Modifier.size(38.dp)) {
                Icon(
                    imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                    contentDescription = "收藏",
                    tint = if (isFavorite) palette.amber else palette.textSecondary.copy(alpha = 0.6f),
                    modifier = Modifier.size(22.dp)
                )
            }
            StationMoreButton(onSchedule)
        }
    }
}

@Composable
private fun StationMoreButton(onSchedule: () -> Unit) {
    val palette = LocalRadioPalette.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { expanded = true }, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.MoreVert, "电台更多", tint = palette.textSecondary, modifier = Modifier.size(20.dp))
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("加入节目单") },
                leadingIcon = { Icon(Icons.Rounded.Schedule, null) },
                onClick = {
                    expanded = false
                    onSchedule()
                }
            )
        }
    }
}

@Composable
private fun ReorderIconButton(
    icon: ImageVector,
    desc: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalRadioPalette.current
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.size(34.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (enabled) palette.amber else palette.textSecondary.copy(alpha = 0.25f),
            modifier = Modifier.size(19.dp)
        )
    }
}

@Composable
private fun ScheduleReminderRow(text: String, onOpen: () -> Unit) {
    val palette = LocalRadioPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.emeraldSoft)
            .clickable(onClick = onOpen)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Schedule, null, tint = palette.amber, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            color = palette.textPrimary,
            fontSize = 12.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun BottomPlayerDock(
    state: RadioUiState,
    onExpand: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onOpenLines: () -> Unit,
    onOpenSleep: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val haptic = LocalHapticFeedback.current
    val pb = state.playback
    val st = pb.station
    val isPlaying = pb.status is PlaybackStatus.Playing

    var accumSwipeX by remember { mutableFloatStateOf(0f) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { accumSwipeX = 0f },
                    onHorizontalDrag = { _, dragAmount -> accumSwipeX += dragAmount },
                    onDragEnd = {
                        if (accumSwipeX < -72f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onNext()
                        } else if (accumSwipeX > 72f) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPrev()
                        }
                        accumSwipeX = 0f
                    }
                )
            }
            .clickable { if (st != null) onExpand() },
        color = palette.surfaceElevated
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(
                    horizontal = MiniDockLayout.HORIZONTAL_PADDING_DP.dp,
                    vertical = 8.dp
                )
        ) {
            // v2.0.2 (B): zones swapped — LEFT = ⏮ ▶ ⏭ (fixed width), RIGHT = name + status.
            // The swipe gesture stays on the Surface above, so the control zone never
            // swallows the left/right swipe-to-switch-station gesture.
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportControlGroup(
                    isActive = pb.isActive,
                    onPrev = onPrev,
                    onTogglePlayPause = onTogglePlayPause,
                    onNext = onNext,
                    modifier = Modifier.width(MiniDockLayout.controlGroupWidthDp.dp)
                )

                Spacer(Modifier.width(MiniDockLayout.GAP_CONTROL_TO_INFO_DP.dp))

                // RIGHT: station name (always complete) + compact status, right aligned.
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.End
                    ) {
                        AutoFitText(
                            text = st?.name ?: "点选任意电台立即收听",
                            color = palette.textPrimary,
                            fontSize = 15.sp,
                            minFontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            textAlign = TextAlign.End,
                            fillWidth = true,
                            lineHeightScale = 1.18f
                        )
                        Spacer(Modifier.height(2.dp))
                        FittingSingleLineText(
                            candidates = dockInfoCandidates(state, st, pb),
                            color = palette.textSecondary,
                            fontSize = 10.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    Spacer(Modifier.width(MiniDockLayout.GAP_TEXT_TO_BADGE_DP.dp))
                    // The old bottom-left FM plate is folded into the information block (~32dp).
                    if (st != null) {
                        StationBadge(
                            station = st,
                            isCurrent = true,
                            isPlaying = isPlaying,
                            audioLevel = pb.audioLevel,
                            size = MiniDockLayout.BADGE_DP.dp
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .size(MiniDockLayout.BADGE_DP.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(palette.amberSoft),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.GraphicEq, null, tint = palette.amber, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (st != null) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProtocolLatencyPill(
                        snapshot = pb,
                        onClick = onOpenLines,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    Spacer(Modifier.weight(0.01f))
                    MiniChip(
                        icon = Icons.Rounded.SwapHoriz,
                        label = "线路",
                        active = false,
                        onClick = onOpenLines
                    )
                    val sleepMin = if (pb.sleepRemainingSec > 0) ((pb.sleepRemainingSec + 59) / 60).toInt() else 0
                    MiniChip(
                        icon = Icons.Rounded.Bedtime,
                        label = if (sleepMin > 0) "${sleepMin}m" else "定时",
                        active = sleepMin > 0,
                        onClick = onOpenSleep
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniChip(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val fg = if (active) palette.amber else palette.textSecondary
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(if (active) palette.amberSoft else palette.card)
            .border(1.dp, if (active) palette.amber.copy(alpha = 0.5f) else palette.border.copy(alpha = 0.6f), RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(13.dp))
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            softWrap = false
        )
    }
}

/**
 * v2.0.2 (B) — the transport group that now lives on the LEFT of the mini player bar.
 *
 * Fixed 3 x 48dp = 144dp (see [MiniDockLayout]), so every button keeps a >= 48dp tap
 * target and the right hand information block gets a predictable width.
 * Play/pause stays the visual primary (filled amber disc), ⏮/⏭ are secondary outlines.
 */
@Composable
private fun TransportControlGroup(
    isActive: Boolean,
    onPrev: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    val hit = MiniDockLayout.CONTROL_HIT_TARGET_DP.dp
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(hit)
                .clip(CircleShape)
                .clickable(onClick = onPrev),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.SkipPrevious, "上一台", tint = palette.textPrimary, modifier = Modifier.size(26.dp))
        }
        Box(
            modifier = Modifier
                .size(hit)
                .clip(CircleShape)
                .background(palette.amber)
                .clickable(onClick = onTogglePlayPause),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isActive) "暂停" else "播放",
                tint = Color(0xFF1A1100),
                modifier = Modifier.size(28.dp)
            )
        }
        Box(
            modifier = Modifier
                .size(hit)
                .clip(CircleShape)
                .clickable(onClick = onNext),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.SkipNext, "下一台", tint = palette.textPrimary, modifier = Modifier.size(26.dp))
        }
    }
}

/**
 * Metadata line of the mini bar, richest → most compact.
 *
 * The old "... · 左右滑切台" tail is gone: it was the string that used to be cut into
 * "左右滑…". The swipe gesture itself is untouched, only its redundant label is dropped.
 */
private fun dockInfoCandidates(state: RadioUiState, st: Station?, pb: PlaybackSnapshot): List<String> {
    if (st == null) {
        val total = state.allStations.size
        return listOf(
            "已优化 $total 个纯净华语台 · HLS 优先",
            "已优化 $total 个华语台",
            "$total 个华语台"
        )
    }
    // "蜻蜓 HLS" -> "蜻蜓": the protocol already lives in the status pill right below,
    // so the information block stays dense instead of repeating it.
    val rawCluster = pb.route.clusterLabel.trim()
    val cluster = rawCluster
        .split(' ')
        .filter { it.isNotBlank() && !it.equals(pb.route.protocol.badge, ignoreCase = true) }
        .joinToString(" ")
    val duration = formatDurationSec(pb.listenedSec)
    return buildList {
        if (cluster.isNotEmpty()) {
            add("$cluster · $duration")
            add(cluster)
        }
        add(duration)
    }
}
