package com.eric.zradio.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eric.zradio.R
import com.eric.zradio.ui.theme.LocalRadioPalette
import com.eric.zradio.ui.theme.RadioPalette

/**
 * Unified 1mm matte micro-depth surface: subtle 3% top-to-bottom tone gradient + 1px hairline border
 * + delicate top highlight rim. Avoids heavy 3D glow or flat lifeless boxes.
 */
fun Modifier.microSurface(
    topColor: Color,
    bottomColor: Color,
    borderColor: Color,
    topHighlight: Color,
    cornerRadius: Dp = 16.dp
): Modifier = this
    .clip(RoundedCornerShape(cornerRadius))
    .background(Brush.verticalGradient(listOf(topColor, bottomColor)))
    .border(1.dp, borderColor, RoundedCornerShape(cornerRadius))
    .drawBehind {
        val inset = cornerRadius.toPx().coerceAtMost(size.width * 0.25f)
        drawLine(
            color = topHighlight,
            start = Offset(inset * 0.55f, 0.75.dp.toPx()),
            end = Offset(size.width - inset * 0.55f, 0.75.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

/**
 * Brand icon for Xinyu Radio: folded Play-FM ribbon matching the adaptive launcher icon 1:1.
 * Automatically switches between the porcelain daylight mark and royal-indigo night mark.
 */
@Composable
fun BrandTunerMark(
    size: Dp = 24.dp,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    val shape = RoundedCornerShape(size * 0.23f)
    val resId = if (palette.isDark) R.drawable.ic_brand_xinyu_dark else R.drawable.ic_brand_xinyu_light
    Image(
        painter = painterResource(id = resId),
        contentDescription = "心遇电台",
        contentScale = ContentScale.Crop,
        modifier = modifier
            .size(size)
            .clip(shape)
    )
}

/**
 * Precision horizontal tuner dial for Car stage.
 * Zero infinite animation overhead when paused (honors head-unit CPU budget).
 */
@Composable
fun HorizontalTunerScale(
    centerLabel: String,
    isPlaying: Boolean,
    audioLevel: Float,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    val breathe = if (isPlaying) {
        val inf = rememberInfiniteTransition(label = "tunerNeedle")
        val p by inf.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulse"
        )
        p
    } else {
        0f
    }

    Column(modifier = modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
        ) {
            val padX = 12.dp.toPx()
            val usableW = (size.width - padX * 2f).coerceAtLeast(20f)
            val cy = size.height * 0.5f
            drawLine(
                color = palette.tick.copy(alpha = palette.tick.alpha * 0.65f),
                start = Offset(padX, cy),
                end = Offset(size.width - padX, cy),
                strokeWidth = 1.dp.toPx()
            )
            val count = 32
            val mid = count / 2
            val step = usableW / count
            val tickW = 1.4.dp.toPx()
            for (i in 0..count) {
                if (i == mid) continue
                val x = padX + i * step
                val major = i % 4 == 0
                val dist = kotlin.math.abs(i - mid)
                val boost = if (isPlaying && dist <= 3) (1f + (audioLevel.coerceIn(0f, 1f) * 0.35f + breathe * 0.12f) * (4 - dist) / 4f) else 1f
                val baseH = (if (major) 15.dp else 8.dp).toPx() * boost
                drawRoundRect(
                    color = if (major) palette.tickMajor else palette.tick,
                    topLeft = Offset(x - tickW * 0.5f, cy - baseH * 0.5f),
                    size = Size(tickW, baseH),
                    cornerRadius = CornerRadius(tickW * 0.5f, tickW * 0.5f)
                )
            }
            val needleW = 3.dp.toPx()
            val needleH = (28.dp.toPx() + (if (isPlaying) 3.dp.toPx() * (audioLevel * 0.6f + breathe * 0.4f) else 0f))
                .coerceAtMost(size.height - 2.dp.toPx())
            val cx = padX + mid * step
            drawRoundRect(
                brush = Brush.verticalGradient(listOf(palette.accentHi, palette.accent)),
                topLeft = Offset(cx - needleW * 0.5f, cy - needleH * 0.5f),
                size = Size(needleW, needleH),
                cornerRadius = CornerRadius(needleW * 0.5f, needleW * 0.5f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                Text("88.0", color = palette.textDim, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = centerLabel,
                    color = palette.accent,
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                Text("108.0", color = palette.textDim, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
            }
        }
    }
}

/**
 * Compact inline tuner scale for phone bottom dock.
 */
@Composable
fun MiniTunerScale(
    isPlaying: Boolean,
    audioLevel: Float,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    Canvas(modifier = modifier.height(12.dp)) {
        val count = 14
        val mid = count / 2
        val pad = 4.dp.toPx()
        val step = ((size.width - pad * 2f).coerceAtLeast(16f)) / count
        val cy = size.height * 0.5f
        for (i in 0..count) {
            val x = pad + i * step
            val isMid = i == mid
            val w = if (isMid) 2.2.dp.toPx() else 1.2.dp.toPx()
            val h = when {
                isMid -> (9.dp.toPx() + if (isPlaying) 2.dp.toPx() * audioLevel.coerceIn(0f, 1f) else 0f)
                i % 3 == 0 -> 6.5.dp.toPx()
                else -> 3.8.dp.toPx()
            }
            drawRoundRect(
                color = if (isMid) palette.accent else palette.tick,
                topLeft = Offset(x - w * 0.5f, cy - h * 0.5f),
                size = Size(w, h),
                cornerRadius = CornerRadius(w * 0.5f, w * 0.5f)
            )
        }
    }
}

/**
 * Active row right-side 3-bar tuner pulse (mirrors app icon motif).
 */
@Composable
fun RowTunerIndicator(
    isPlaying: Boolean,
    audioLevel: Float,
    modifier: Modifier = Modifier
) {
    val palette = LocalRadioPalette.current
    LiveWaveform(
        isPlaying = isPlaying,
        audioLevel = audioLevel,
        barCount = 3,
        barWidth = 2.6.dp,
        maxHeight = 16.dp,
        color = palette.accent,
        modifier = modifier
    )
}
