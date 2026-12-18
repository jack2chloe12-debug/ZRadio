package com.eric.zradio.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.zradio.model.PlaybackSnapshot
import com.eric.zradio.model.PlaybackStatus
import com.eric.zradio.model.StreamProtocol
import com.eric.zradio.ui.theme.LocalRadioPalette

@Composable
fun LiveWaveform(
    isPlaying: Boolean,
    audioLevel: Float,
    barCount: Int = 4,
    barWidth: Dp = 3.dp,
    maxHeight: Dp = 18.dp,
    color: Color = LocalRadioPalette.current.emerald,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "wave")
    val phases = listOf(0, 140, 280, 90, 210)

    Row(
        modifier = modifier.height(maxHeight),
        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (i in 0 until barCount) {
            val anim by infinite.animateFloat(
                initialValue = 0.25f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 480 + (i * 95), easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "bar$i"
            )
            val levelBoost = (0.35f + audioLevel * 0.65f).coerceIn(0.35f, 1f)
            val targetFraction = if (isPlaying) {
                val mod = ((phases[i % phases.size] % 100) / 300f)
                ((anim * levelBoost) + mod).coerceIn(0.22f, 1f)
            } else {
                0.22f
            }
            val heightFrac by animateFloatAsState(
                targetValue = targetFraction,
                animationSpec = tween(140),
                label = "h$i"
            )
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .height(maxHeight * heightFrac)
                    .clip(RoundedCornerShape(50))
                    .background(color)
            )
        }
    }
}

@Composable
fun ProtocolLatencyPill(
    snapshot: PlaybackSnapshot,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    val route = snapshot.route
    val isHls = route.protocol == StreamProtocol.HLS
    val accent = when (snapshot.status) {
        is PlaybackStatus.Playing -> if (isHls) palette.emerald else palette.amber
        is PlaybackStatus.Buffering, is PlaybackStatus.Probing -> palette.amber
        is PlaybackStatus.Reconnecting, is PlaybackStatus.Error -> palette.coral
        else -> palette.textSecondary
    }
    val bg = when (snapshot.status) {
        is PlaybackStatus.Playing -> if (isHls) palette.emeraldSoft else palette.amberSoft
        is PlaybackStatus.Buffering, is PlaybackStatus.Probing -> palette.amberSoft
        else -> palette.surfaceElevated
    }

    // v2.0.2: compact, single line, NEVER ellipsized. On narrow screens the least
    // important fields are dropped instead of ending in "已暂…".
    val statusWord = when (val st = snapshot.status) {
        is PlaybackStatus.Probing -> "测速${st.candidateCount}"
        is PlaybackStatus.Buffering -> "缓冲"
        is PlaybackStatus.Playing -> null
        is PlaybackStatus.Reconnecting -> "重连${st.attempt}"
        is PlaybackStatus.Error -> "异常"
        PlaybackStatus.Paused -> "暂停"
        PlaybackStatus.Idle -> "就绪"
    }

    val candidates = if (snapshot.station != null) {
        compactRouteStatusCandidates(
            protocolBadge = route.protocol.badge,
            latencyMs = route.latencyMs,
            lineIndex = route.lineIndex,
            lineCount = route.lineCount,
            statusWord = statusWord
        )
    } else {
        listOf("Media3 零断流引擎", "零断流引擎", "Media3")
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(bg)
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(50))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accent)
        )
        FittingSingleLineText(
            candidates = candidates,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.weight(1f, fill = false)
        )
    }
}

fun formatDurationSec(totalSec: Long): String {
    val s = totalSec.coerceAtLeast(0L)
    val h = s / 3600L
    val m = (s % 3600L) / 60L
    val sec = s % 60L
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}
