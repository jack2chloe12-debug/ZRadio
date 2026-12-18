package com.eric.zradio.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Sub-pixel slack so a line that measures "exactly" equal never breaks its last glyph. */
private const val FIT_SLACK_PX = 2

/**
 * v2.0.2 — truncation-free auto-fitting text.
 *
 * The master asked that key text never degrade to half a word plus "…". This
 * composable renders at [fontSize] and then *corrects itself from the real text
 * layout result* (not from a separate measuring pass, which can disagree with the
 * actual layout): while the text wraps to more lines than it may use, or leaves an
 * orphan character alone on the last line, the font size steps down by 0.5sp until
 * it fits on one line (or, for long names, up to [maxLines] full lines).
 */
@Composable
fun AutoFitText(
    text: String,
    color: Color,
    fontSize: TextUnit,
    minFontSize: TextUnit,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null,
    textAlign: TextAlign = TextAlign.Start,
    fillWidth: Boolean = false,
    lineHeightScale: Float = 1.2f
) {
    val maxSize = fontSize.value
    val minSize = minFontSize.value.coerceAtMost(maxSize)
    var sizeState by remember(text, maxSize, minSize, maxLines) { mutableFloatStateOf(maxSize) }
    var ellipsize by remember(text, maxSize, minSize, maxLines) { mutableStateOf(false) }

    Text(
        text = text,
        color = color,
        fontSize = sizeState.sp,
        fontWeight = fontWeight,
        fontFamily = fontFamily,
        lineHeight = (sizeState * lineHeightScale).sp,
        textAlign = textAlign,
        maxLines = maxLines,
        softWrap = true,
        // "…" is the very last resort for a pathologically long name, never the norm.
        overflow = if (ellipsize) TextOverflow.Ellipsis else TextOverflow.Clip,
        modifier = if (fillWidth) Modifier.fillMaxWidth() else Modifier,
        onTextLayout = { result ->
            val lines = result.lineCount
            // A last line holding 1-2 characters looks like a mistake, not a wrap.
            val orphanLine = if (lines > 1) {
                val firstChars = result.getLineEnd(0, visibleEnd = true) - result.getLineStart(0)
                val lastChars = result.getLineEnd(lines - 1, visibleEnd = true) -
                    result.getLineStart(lines - 1)
                lastChars <= 2 && firstChars >= 4
            } else {
                false
            }
            if (result.didOverflowHeight || orphanLine) {
                if (sizeState > minSize) {
                    sizeState = (sizeState - 0.5f).coerceAtLeast(minSize)
                } else if (!ellipsize) {
                    ellipsize = true
                }
            }
        }
    )
}

/**
 * Renders the richest candidate string that fits on one line at [fontSize].
 *
 * [candidates] must be ordered from most informative to most compact
 * (e.g. `HLS · 243ms · 2/3 · 暂停` → `HLS`). Fields are dropped, never truncated.
 */
@Composable
fun FittingSingleLineText(
    candidates: List<String>,
    color: Color,
    fontSize: TextUnit,
    modifier: Modifier = Modifier,
    fontWeight: FontWeight? = null,
    fontFamily: FontFamily? = null
) {
    val cleaned = remember(candidates) { candidates.filter { it.isNotBlank() }.distinct() }
    if (cleaned.isEmpty()) return
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(modifier) {
        val maxWidthPx = constraints.maxWidth
        val chosen = remember(cleaned, maxWidthPx, fontSize, fontWeight, fontFamily) {
            if (maxWidthPx <= 0 || maxWidthPx == Constraints.Infinity) {
                cleaned.first()
            } else {
                val probe = TextStyle(
                    fontSize = fontSize,
                    fontWeight = fontWeight,
                    fontFamily = fontFamily
                )
                cleaned.firstOrNull { candidate ->
                    // Measure UNBOUNDED: TextMeasurer clamps its result to the passed
                    // constraints, so measuring with maxWidthPx would always "fit".
                    measurer.measure(
                        text = candidate,
                        style = probe,
                        overflow = TextOverflow.Clip,
                        softWrap = false,
                        maxLines = 1,
                        constraints = Constraints()
                    ).size.width <= maxWidthPx - FIT_SLACK_PX
                } ?: cleaned.last()
            }
        }
        Text(
            text = chosen,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            fontFamily = fontFamily,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )
    }
}

/**
 * 4dp breathing dot that marks "this is the station currently on air" after the
 * protocol/agency sub-line was removed from the list rows.
 */
@Composable
fun BreathingDot(
    color: Color,
    size: Dp = 4.dp
) {
    val transition = rememberInfiniteTransition(label = "breath")
    val alpha by transition.animateFloat(
        initialValue = 0.3f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathAlpha"
    )
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(color.copy(alpha = alpha))
    )
}
