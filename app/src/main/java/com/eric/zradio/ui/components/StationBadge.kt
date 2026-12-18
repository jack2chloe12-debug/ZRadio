package com.eric.zradio.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.zradio.model.Station
import com.eric.zradio.ui.theme.LocalRadioPalette

/**
 * High-recognition station badge replacing monotonous single-character "广" boxes:
 * - Displays crisp FM/AM frequency plate (e.g. FM / 97.4) with subtle category tinting
 * - Falls back to a distinctive 2-character short name when no frequency exists
 * - Switches smoothly to animated LiveWaveform when currently playing
 */
@Composable
fun StationBadge(
    station: Station,
    isCurrent: Boolean,
    isPlaying: Boolean,
    audioLevel: Float,
    size: Dp = 48.dp,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    val badge = station.badgeInfo()
    val accent = categoryAccent(station.category, palette.isDark)
    val bg = if (isCurrent) palette.amberSoft else accent.copy(alpha = if (palette.isDark) 0.16f else 0.12f)
    // v2.0.2: the FM plate alone carries "on air" in the list, so the accent outline is
    // drawn a touch heavier for the current station.
    val borderCol = if (isCurrent) palette.amber.copy(alpha = 0.95f) else accent.copy(alpha = 0.35f)
    val borderWidth = if (isCurrent) 1.5.dp else 1.dp
    val compact = size <= 36.dp
    val shape = RoundedCornerShape(13.dp)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bg)
            .border(borderWidth, borderCol, shape),
        contentAlignment = Alignment.Center
    ) {
        if (isCurrent && isPlaying && !compact) {
            LiveWaveform(
                isPlaying = true,
                audioLevel = audioLevel,
                barCount = 4,
                barWidth = if (size >= 56.dp) 4.dp else 3.dp,
                maxHeight = if (size >= 56.dp) 24.dp else 18.dp,
                color = palette.amber
            )
        } else if (badge.isFrequency) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = badge.topLabel ?: "FM",
                    color = if (isCurrent) palette.amber else accent,
                    fontSize = when {
                        compact -> 7.5.sp
                        size >= 56.dp -> 10.sp
                        else -> 9.sp
                    },
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = if (compact) 8.sp else 10.sp
                )
                Text(
                    text = badge.mainText,
                    color = if (isCurrent) palette.amber else palette.textPrimary,
                    fontSize = when {
                        // compact plates (mini bar / dock) must fit "105.2" inside 32dp
                        compact -> when {
                            badge.mainText.length >= 5 -> 8.5.sp
                            badge.mainText.length == 4 -> 9.5.sp
                            else -> 11.5.sp
                        }
                        size >= 56.dp -> 15.sp
                        badge.mainText.length >= 5 -> 11.5.sp
                        else -> 13.sp
                    },
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = if (compact) 11.sp else 15.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        } else {
            Text(
                text = badge.mainText,
                color = if (isCurrent) palette.amber else accent,
                fontSize = when {
                    compact -> (if (badge.mainText.length >= 2) 12.sp else 14.sp)
                    badge.mainText.length >= 2 -> (if (size >= 56.dp) 16.sp else 14.sp)
                    else -> 18.sp
                },
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

private fun categoryAccent(category: String, isDark: Boolean): Color = when (category) {
    "交通" -> if (isDark) Color(0xFFFB923C) else Color(0xFFEA580C)
    "新闻" -> if (isDark) Color(0xFF38BDF8) else Color(0xFF0284C7)
    "财经" -> if (isDark) Color(0xFFFBBF24) else Color(0xFFD97706)
    "音乐" -> if (isDark) Color(0xFFA78BFA) else Color(0xFF7C3AED)
    "文艺" -> if (isDark) Color(0xFFF472B6) else Color(0xFFDB2777)
    else -> if (isDark) Color(0xFF34D399) else Color(0xFF059669)
}
