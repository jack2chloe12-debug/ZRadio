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
 * Unified calm station frequency chip (90/8/2 restraint: no rainbow border clutter).
 * Active station illuminates in the selected accent; inactive stays crisp neutral typography.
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
    val bg = if (isCurrent) palette.accentSoft else palette.chipBg
    val borderCol = if (isCurrent) Color.Transparent else palette.border
    val compact = size <= 36.dp
    val shape = RoundedCornerShape(12.dp)

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderCol, shape),
        contentAlignment = Alignment.Center
    ) {
        if (isCurrent && isPlaying && !compact) {
            LiveWaveform(
                isPlaying = true,
                audioLevel = audioLevel,
                barCount = 3,
                barWidth = if (size >= 56.dp) 3.5.dp else 2.8.dp,
                maxHeight = if (size >= 56.dp) 22.dp else 17.dp,
                color = palette.accent
            )
        } else if (badge.isFrequency) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = badge.topLabel ?: "FM",
                    color = if (isCurrent) palette.accent else palette.textDim,
                    fontSize = when {
                        compact -> 7.5.sp
                        size >= 56.dp -> 10.sp
                        else -> 8.5.sp
                    },
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = if (compact) 8.sp else 10.sp
                )
                Text(
                    text = badge.mainText,
                    color = if (isCurrent) palette.accent else palette.textPrimary,
                    fontSize = when {
                        compact -> when {
                            badge.mainText.length >= 5 -> 8.5.sp
                            badge.mainText.length == 4 -> 9.5.sp
                            else -> 11.sp
                        }
                        size >= 56.dp -> 15.sp
                        badge.mainText.length >= 5 -> 11.5.sp
                        else -> 13.sp
                    },
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    lineHeight = if (compact) 11.sp else 15.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }
        } else {
            Text(
                text = badge.mainText,
                color = if (isCurrent) palette.accent else palette.textSecondary,
                fontSize = when {
                    compact -> (if (badge.mainText.length >= 2) 11.5.sp else 13.5.sp)
                    badge.mainText.length >= 2 -> (if (size >= 56.dp) 15.sp else 13.sp)
                    else -> 16.sp
                },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                softWrap = false
            )
        }
    }
}
