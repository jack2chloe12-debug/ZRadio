package com.eric.zradio.model

sealed interface PlaybackStatus {
    data object Idle : PlaybackStatus
    data class Probing(val candidateCount: Int) : PlaybackStatus
    data class Buffering(val bufferedMs: Long = 0L) : PlaybackStatus
    data class Playing(val bufferedMs: Long = 0L) : PlaybackStatus
    data object Paused : PlaybackStatus
    data class Reconnecting(val attempt: Int, val nextRetrySec: Int) : PlaybackStatus
    data class Error(val message: String) : PlaybackStatus
}

data class RouteMetrics(
    val lineIndex: Int = 0,
    val lineCount: Int = 0,
    val url: String = "",
    val protocol: StreamProtocol = StreamProtocol.OTHER,
    val clusterId: String = "",
    val clusterLabel: String = "",
    val latencyMs: Long? = null,
    val bufferedMs: Long = 0L,
    val bitrateKbps: Int = 0
)

data class PlaybackSnapshot(
    val station: Station? = null,
    val status: PlaybackStatus = PlaybackStatus.Idle,
    val route: RouteMetrics = RouteMetrics(),
    val listenedSec: Long = 0L,
    val sleepRemainingSec: Long = 0L,
    val audioLevel: Float = 0f,
    val autoGainDb: Float = 0f,
    val totalGainDb: Float = 0f,
    val failoverNotice: String? = null
) {
    val isActive: Boolean
        get() = status is PlaybackStatus.Playing ||
            status is PlaybackStatus.Buffering ||
            status is PlaybackStatus.Probing ||
            status is PlaybackStatus.Reconnecting
}

enum class ThemeMode {
    DARK, LIGHT, SYSTEM
}

enum class AccentStyle(val label: String, val tagline: String) {
    FROST_INDIGO("星夜霜靛", "冰蓝冷靛"),
    GLACIER_CYAN("冰川青蓝", "清冽天青"),
    AURORA_TEAL("极光松石", "声学蓝青"),
    WARM_AMBER("暖炭暮金", "星愿暖调")
}

enum class CarModeOption {
    AUTO, ON, OFF
}

enum class StationTab(val key: String, val label: String) {
    FAVORITES("favorites", "收藏"),
    RECENT("recent", "最近"),
    ALL("all", "全部"),
    MAINLAND("mainland", "大陆"),
    HKMO("hkmo", "港澳"),
    TAIWAN("taiwan", "台湾"),
    OVERSEAS("overseas", "海外"),
    CUSTOM("custom", "自定义")
}
