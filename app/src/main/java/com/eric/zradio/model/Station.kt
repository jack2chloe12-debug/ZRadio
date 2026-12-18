package com.eric.zradio.model

enum class StreamProtocol(val badge: String) {
    HLS("HLS"),
    AAC("AAC"),
    MP3("MP3"),
    OTHER("LIVE")
}

data class StreamLine(
    val url: String,
    val protocol: StreamProtocol,
    val clusterId: String,
    val clusterLabel: String,
    val isLowPriorityElb: Boolean = false
)

data class StationBadgeInfo(
    val topLabel: String?,
    val mainText: String,
    val isFrequency: Boolean
)

data class Station(
    val id: Int,
    val name: String,
    val group: String = "",
    val region: String = "中国大陆",
    val category: String = "综合",
    val frequency: String = "",
    val codec: String = "",
    val gainDb: Float = 0f,
    val lines: List<StreamLine> = emptyList(),
    val isCustom: Boolean = false
) {
    val initial: String
        get() = name.trim().takeIf { it.isNotEmpty() }?.substring(0, 1) ?: "Z"

    val primaryProtocol: StreamProtocol
        get() = lines.firstOrNull()?.protocol ?: StreamProtocol.OTHER

    /**
     * High-recognition left badge:
     * - Parses FM/AM frequency (e.g. "FM 97.4" -> top="FM", main="97.4"; "AM774" -> top="AM", main="774")
     * - Falls back to a distinctive 2-char short label (never a sea of identical single "广" boxes!)
     */
    fun badgeInfo(): StationBadgeInfo {
        val src = frequency.ifBlank { name }
        val match = FREQ_RE.find(src)
        if (match != null) {
            val band = match.groupValues[1].uppercase().ifBlank { "FM" }
            val num = match.groupValues[2]
            return StationBadgeInfo(topLabel = band, mainText = num, isFrequency = true)
        }
        val clean = name.trim()
            .replace("广播电视台", "")
            .replace("人民广播电台", "")
            .replace("广播电台", "")
            .replace("电台", "")
            .replace("广播", "")
            .trim()
        val short = when {
            clean.length >= 2 -> {
                // Skip generic province/city prefix when the remaining name is more distinctive
                val stripped = COMMON_PREFIXES.firstOrNull { clean.startsWith(it) && clean.length - it.length >= 2 }
                    ?.let { clean.removePrefix(it) } ?: clean
                stripped.take(2)
            }
            clean.isNotEmpty() -> clean
            else -> initial
        }
        return StationBadgeInfo(topLabel = null, mainText = short, isFrequency = false)
    }

    fun lineAt(index: Int): StreamLine? =
        lines.getOrNull(index) ?: lines.firstOrNull()

    fun subtitle(): String = buildString {
        if (frequency.isNotBlank()) append(frequency)
        if (group.isNotBlank()) {
            if (isNotEmpty()) append(" · ")
            append(group)
        }
        if (region.isNotBlank() && isEmpty()) append(region)
    }

    companion object {
        private val FREQ_RE = Regex("(FM|AM)\\s*([0-9]{2,4}(?:\\.[0-9]{1,2})?)", RegexOption.IGNORE_CASE)
        private val COMMON_PREFIXES = listOf("广东", "广州", "深圳", "香港", "北京", "上海", "江苏", "浙江", "山东", "四川", "福建", "河南", "河北", "湖北", "湖南", "台湾")
    }
}
