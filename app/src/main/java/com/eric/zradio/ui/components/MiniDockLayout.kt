package com.eric.zradio.ui.components

/**
 * v2.0.2 — pure layout budget for the phone mini player bar.
 *
 * The bar was mirrored in v2.0.2: the transport group [⏮ ▶ ⏭] is now on the LEFT
 * (fixed width) and the station name + status block sits on the RIGHT, right aligned.
 *
 * This file intentionally contains **no Android APIs** so that a plain JVM unit test
 * (./gradlew test) can assert that the two zones never overlap or overflow on
 * 320dp / 360dp / 411dp phones and on wide car screens.
 */
data class MiniDockMetrics(
    /** Width available inside the dock after its horizontal padding. */
    val contentWidthDp: Float,
    /** Fixed width of the left transport control group. */
    val controlGroupWidthDp: Float,
    /** Width left for the right information block (name + badge). */
    val infoBlockWidthDp: Float,
    /** Tap target of one transport button (spec: >= 48dp). */
    val controlHitTargetDp: Float,
    /** Side of the FM frequency plate folded into the information block. */
    val badgeWidthDp: Float,
    /** Width actually available for the station name / status words. */
    val textWidthDp: Float,
    /** True when the text strip is below the readable minimum (reduce fields). */
    val textTooNarrow: Boolean
) {
    /** True when the control group + gap + info block still fit inside the padding. */
    val fits: Boolean
        get() = controlGroupWidthDp + MiniDockLayout.GAP_CONTROL_TO_INFO_DP + infoBlockWidthDp <= contentWidthDp + 0.01f
}

object MiniDockLayout {
    /** Horizontal padding applied on each side of the dock. */
    const val HORIZONTAL_PADDING_DP = 12f

    /** Minimum tap target for every transport button (Material / accessibility). */
    const val CONTROL_HIT_TARGET_DP = 48f

    /** prev + play/pause + next. */
    const val CONTROL_SLOT_COUNT = 3

    const val GAP_CONTROL_TO_INFO_DP = 10f

    /** The FM plate is folded into the information block and shrunk to ~32dp. */
    const val BADGE_DP = 32f

    const val GAP_TEXT_TO_BADGE_DP = 8f

    /** Below this the name strip is no longer comfortably readable. */
    const val MIN_TEXT_WIDTH_DP = 96f

    val controlGroupWidthDp: Float
        get() = CONTROL_HIT_TARGET_DP * CONTROL_SLOT_COUNT

    fun measure(
        screenWidthDp: Float,
        horizontalPaddingDp: Float = HORIZONTAL_PADDING_DP
    ): MiniDockMetrics {
        val content = (screenWidthDp - horizontalPaddingDp * 2f).coerceAtLeast(0f)
        val info = (content - controlGroupWidthDp - GAP_CONTROL_TO_INFO_DP).coerceAtLeast(0f)
        val text = (info - BADGE_DP - GAP_TEXT_TO_BADGE_DP).coerceAtLeast(0f)
        return MiniDockMetrics(
            contentWidthDp = content,
            controlGroupWidthDp = controlGroupWidthDp,
            infoBlockWidthDp = info,
            controlHitTargetDp = CONTROL_HIT_TARGET_DP,
            badgeWidthDp = BADGE_DP,
            textWidthDp = text,
            textTooNarrow = text < MIN_TEXT_WIDTH_DP
        )
    }
}

/**
 * Compact one-line route/health summary for the mini bar and the car console.
 *
 * Ordered richest → most compact; the UI renders the first entry that fits, so a
 * narrow screen drops fields instead of showing "已暂…".
 */
fun compactRouteStatusCandidates(
    protocolBadge: String,
    latencyMs: Long?,
    lineIndex: Int,
    lineCount: Int,
    statusWord: String?
): List<String> {
    val latency = latencyMs?.let { "${it}ms" }
    val lineRatio = if (lineCount > 1) "${lineIndex + 1}/$lineCount" else null
    val status = statusWord?.takeIf { it.isNotBlank() }
    val full = listOfNotNull(protocolBadge, latency, lineRatio, status).joinToString(" · ")
    val metricsOnly = listOfNotNull(protocolBadge, latency, lineRatio).joinToString(" · ")
    val shortMetrics = listOfNotNull(protocolBadge, latency).joinToString(" · ")
    return listOf(full, metricsOnly, shortMetrics, protocolBadge).distinct()
}

/** Short, non-truncatable status words (replaces "已暂停"/"缓冲中"/"重连 #2"). */
fun compactStatusWord(isActive: Boolean, isPaused: Boolean, reconnectingAttempt: Int?, isError: Boolean): String? =
    when {
        isError -> "异常"
        reconnectingAttempt != null -> "重连$reconnectingAttempt"
        isPaused -> "暂停"
        isActive -> null
        else -> "就绪"
    }
