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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.VerticalAlignTop
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.Station
import com.eric.zradio.model.StationTab
import com.eric.zradio.ui.RadioUiState
import com.eric.zradio.ui.theme.LocalRadioPalette

/**
 * Driving / Car Head-Unit Dashboard Layout (e.g. Geely Xingyuan landscape screen).
 *
 * Ergonomic invariants:
 * - Every primary control has touch target >= 64dp (playback >= 72~84dp) for zero-mistap operation.
 * - Frequency micro-badges make stations distinguishable in peripheral vision.
 * - Supports explicit Favorites reordering (Pin Top / Up / Down) on car touchscreens too.
 */
@Composable
fun CarLayout(
    state: RadioUiState,
    onSelectTab: (StationTab) -> Unit,
    onPlayStation: (Station) -> Unit,
    onToggleFavorite: (Station) -> Unit,
    onToggleReorderMode: () -> Unit,
    onMoveFavoriteUp: (Int) -> Unit,
    onMoveFavoriteDown: (Int) -> Unit,
    onPinFavoriteToTop: (Int) -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onOpenLines: () -> Unit,
    onOpenSleep: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitCarMode: () -> Unit,
    onCycleTheme: () -> Unit
) {
    val palette = LocalRadioPalette.current
    val pb = state.playback
    val cur = pb.station
    val isPlaying = pb.status is PlaybackStatus.Playing

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.bg)
            .windowInsetsPadding(WindowInsets.statusBars)
            .navigationBarsPadding()
            .padding(12.dp)
    ) {
        val wideThreeCol = maxWidth >= 860.dp
        val carTabs = listOf(StationTab.FAVORITES, StationTab.RECENT, StationTab.ALL, StationTab.MAINLAND, StationTab.HKMO, StationTab.TAIWAN)

        Row(
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Wide car screen (>=860dp): dedicated left navigation rail
            if (wideThreeCol) {
                Column(
                    modifier = Modifier
                        .width(168.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(22.dp))
                        .background(palette.surface)
                        .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Radio, null, tint = palette.amber, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("ZRadio", color = palette.textPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    }

                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(carTabs) { _, tab ->
                            val active = state.selectedTab == tab
                            val cnt = state.tabCounts[tab] ?: 0
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(64.dp)
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (active) palette.amberSoft else palette.card)
                                    .border(
                                        1.5.dp,
                                        if (active) palette.amber else palette.border.copy(alpha = 0.6f),
                                        RoundedCornerShape(16.dp)
                                    )
                                    .clickable { onSelectTab(tab) }
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (tab == StationTab.FAVORITES) "★ ${tab.label}" else tab.label,
                                        color = if (active) palette.amber else palette.textPrimary,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "$cnt",
                                        color = palette.textSecondary,
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CarIconButton(
                            icon = if (palette.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            desc = "昼夜",
                            onClick = onCycleTheme,
                            modifier = Modifier.weight(1f).height(64.dp)
                        )
                        CarIconButton(
                            icon = Icons.Rounded.PhoneAndroid,
                            desc = "手机版",
                            onClick = onExitCarMode,
                            modifier = Modifier.weight(1f).height(64.dp)
                        )
                    }
                }
            }

            // Station List Column (guaranteed generous width on both 2-col phone landscape & 3-col car head unit!)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(22.dp))
                    .background(palette.surface)
                    .border(1.dp, palette.border, RoundedCornerShape(22.dp))
                    .padding(12.dp)
            ) {
                // Compact landscape (<860dp): horizontal large tab bar + quick theme/exit icons above station list
                if (!wideThreeCol) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            carTabs.forEach { tab ->
                                val active = state.selectedTab == tab
                                val cnt = state.tabCounts[tab] ?: 0
                                Box(
                                    modifier = Modifier
                                        .height(44.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (active) palette.amberSoft else palette.card)
                                        .border(1.dp, if (active) palette.amber else palette.border, RoundedCornerShape(12.dp))
                                        .clickable { onSelectTab(tab) }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = if (tab == StationTab.FAVORITES) "★ ${tab.label} $cnt" else "${tab.label} $cnt",
                                        color = if (active) palette.amber else palette.textPrimary,
                                        fontSize = 13.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        CarIconButton(
                            icon = if (palette.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                            desc = "昼夜",
                            onClick = onCycleTheme,
                            modifier = Modifier.size(44.dp)
                        )
                        CarIconButton(
                            icon = Icons.Rounded.PhoneAndroid,
                            desc = "手机版",
                            onClick = onExitCarMode,
                            modifier = Modifier.size(44.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 4.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${state.selectedTab.label} · ${state.visibleStations.size} 个电台",
                        color = palette.textSecondary,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium
                    )
                    if (state.selectedTab == StationTab.FAVORITES && state.visibleStations.size > 1) {
                        val sorting = state.reorderFavoritesMode
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (sorting) palette.amberSoft else palette.card)
                                .border(1.dp, if (sorting) palette.amber else palette.border, RoundedCornerShape(12.dp))
                                .clickable(onClick = onToggleReorderMode)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                if (sorting) Icons.Rounded.Check else Icons.Rounded.SwapVert,
                                null,
                                tint = if (sorting) palette.amber else palette.textPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                if (sorting) "完成排序" else "排序",
                                color = if (sorting) palette.amber else palette.textPrimary,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    itemsIndexed(state.visibleStations, key = { _, s -> s.id }) { index, station ->
                        val active = cur?.id == station.id
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(70.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (active) palette.cardActive else palette.card)
                                .border(
                                    width = if (active) 2.dp else 1.dp,
                                    color = if (active) palette.amber else palette.border.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(16.dp)
                                )
                                .clickable { onPlayStation(station) }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StationBadge(
                                station = station,
                                isCurrent = active,
                                isPlaying = active && isPlaying,
                                audioLevel = pb.audioLevel,
                                size = 50.dp
                            )
                            Spacer(Modifier.width(12.dp))
                            // v2.0.2 (A): single-line row for car screens too — the
                            // "HLS · 机构" sub-line is gone, the name is larger and never truncated.
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AutoFitText(
                                    text = station.name,
                                    color = if (active) palette.amber else palette.textPrimary,
                                    fontSize = 19.sp,
                                    minFontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 2,
                                    lineHeightScale = 1.15f,
                                    modifier = Modifier.weight(1f, fill = false)
                                )
                                if (active) {
                                    Spacer(Modifier.width(8.dp))
                                    BreathingDot(
                                        color = if (isPlaying) palette.amber else palette.textSecondary,
                                        size = 5.dp
                                    )
                                }
                            }
                            if (state.reorderFavoritesMode) {
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                    CarReorderBtn(Icons.Rounded.VerticalAlignTop, "置顶", index > 0) { onPinFavoriteToTop(station.id) }
                                    CarReorderBtn(Icons.Rounded.ArrowUpward, "上移", index > 0) { onMoveFavoriteUp(station.id) }
                                    CarReorderBtn(Icons.Rounded.ArrowDownward, "下移", index < state.visibleStations.lastIndex) { onMoveFavoriteDown(station.id) }
                                }
                            } else {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .clickable { onToggleFavorite(station) },
                                    contentAlignment = Alignment.Center
                                ) {
                                    val fav = state.isFavorite(station.id)
                                    Icon(
                                        imageVector = if (fav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                        contentDescription = "收藏",
                                        tint = if (fav) palette.amber else palette.textSecondary,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Right Giant Driving Console (adaptive width: 300dp on compact landscape, 340dp on car screen)
            val consoleWidth = if (wideThreeCol) 340.dp else 300.dp
            Column(
                modifier = Modifier
                    .width(consoleWidth)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(24.dp))
                    .background(palette.surfaceElevated)
                    .border(1.5.dp, palette.amber.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // v2.0.2 (B): the two zones are exchanged in driving mode as well —
                // the giant transport group now comes FIRST (it is the primary action),
                // the station information block follows it.
                // Primary Giant Transport Controls (>= 68dp / 82dp, unchanged v2.0.1 sizes)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CarTransportButton(Icons.Rounded.SkipPrevious, "上一台", 68.dp, false, onPrev)
                    CarTransportButton(
                        icon = if (pb.isActive) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        desc = if (pb.isActive) "暂停" else "播放",
                        size = 82.dp,
                        primary = true,
                        onClick = onTogglePlayPause
                    )
                    CarTransportButton(Icons.Rounded.SkipNext, "下一台", 68.dp, false, onNext)
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    ProtocolLatencyPill(snapshot = pb, onClick = onOpenLines)
                    Spacer(Modifier.height(12.dp))
                    AutoFitText(
                        text = cur?.name ?: "选择左侧电台",
                        color = palette.textPrimary,
                        fontSize = 22.sp,
                        minFontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 2,
                        textAlign = TextAlign.Center,
                        fillWidth = true
                    )
                    Spacer(Modifier.height(4.dp))
                    AutoFitText(
                        text = cur?.subtitle()?.ifBlank { cur.region } ?: "驾驶仪表盘模式 · 屏幕常亮防误触",
                        color = palette.textSecondary,
                        fontSize = 13.5.sp,
                        minFontSize = 10.sp,
                        maxLines = 1,
                        textAlign = TextAlign.Center,
                        fillWidth = true
                    )
                    Spacer(Modifier.height(10.dp))
                    if (cur != null) {
                        LiveWaveform(
                            isPlaying = isPlaying,
                            audioLevel = pb.audioLevel,
                            barCount = 5,
                            barWidth = 6.dp,
                            maxHeight = 28.dp,
                            color = if (isPlaying) palette.emerald else palette.textSecondary
                        )
                    }
                }

                // Secondary Driving Actions (all >= 64dp tall)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val fav = cur != null && state.isFavorite(cur.id)
                    CarBottomPill(
                        icon = if (fav) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                        label = if (fav) "已收藏" else "收藏",
                        active = fav,
                        onClick = { cur?.let(onToggleFavorite) },
                        modifier = Modifier.weight(1f)
                    )
                    CarBottomPill(
                        icon = Icons.Rounded.SwapHoriz,
                        label = "切线",
                        active = false,
                        onClick = onOpenLines,
                        modifier = Modifier.weight(1f)
                    )
                    val sleepMin = if (pb.sleepRemainingSec > 0) ((pb.sleepRemainingSec + 59) / 60).toInt() else 0
                    CarBottomPill(
                        icon = Icons.Rounded.Bedtime,
                        label = if (sleepMin > 0) "${sleepMin}m" else "定时",
                        active = sleepMin > 0,
                        onClick = onOpenSleep,
                        modifier = Modifier.weight(1f)
                    )
                    CarBottomPill(
                        icon = Icons.Rounded.Settings,
                        label = "设置",
                        active = false,
                        onClick = onOpenSettings,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CarReorderBtn(icon: ImageVector, desc: String, enabled: Boolean, onClick: () -> Unit) {
    val palette = LocalRadioPalette.current
    Box(
        modifier = Modifier
            .size(54.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) palette.amberSoft else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (enabled) palette.amber else palette.textSecondary.copy(alpha = 0.25f),
            modifier = Modifier.size(24.dp)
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
            .background(if (primary) palette.amber else palette.card)
            .border(1.5.dp, if (primary) palette.amber else palette.border, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = desc,
            tint = if (primary) Color(0xFF1A1100) else palette.textPrimary,
            modifier = Modifier.size(if (primary) 44.dp else 34.dp)
        )
    }
}

@Composable
private fun CarIconButton(
    icon: ImageVector,
    desc: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .border(1.dp, palette.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = palette.textPrimary, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun CarBottomPill(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    Column(
        modifier = modifier
            .height(66.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) palette.amberSoft else palette.card)
            .border(1.dp, if (active) palette.amber else palette.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, tint = if (active) palette.amber else palette.textPrimary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.height(3.dp))
        Text(
            text = label,
            color = if (active) palette.amber else palette.textSecondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            softWrap = false
        )
    }
}
