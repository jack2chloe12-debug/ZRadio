package com.eric.zradio.replay

/** 实验分支：第三方音频平台的回放数据模型，与原有直播 Station 模型隔离。 */
enum class ReplayPlatform(val label: String, val shortLabel: String) {
    XIMALAYA("喜马拉雅", "喜马拉雅"),
    QINGTING("蜻蜓FM", "蜻蜓FM")
}

data class ReplayStation(
    val key: String,
    val platform: ReplayPlatform,
    val remoteId: String,
    val name: String,
    val category: String = "",
    val region: String = "",
    val coverUrl: String = ""
) {
    val initial: String
        get() = name.trim().takeIf { it.isNotEmpty() }?.substring(0, 1) ?: "台"

    val subtitle: String
        get() = listOf(category, region).filter { it.isNotBlank() }.distinct().joinToString(" · ")
}

enum class ReplayAudioKind { HLS, PROGRESSIVE }

data class ReplayEpisode(
    val key: String,
    val stationKey: String,
    val platform: ReplayPlatform,
    val title: String,
    val dayLabel: String,
    val timeLabel: String,
    val startMs: Long,
    val endMs: Long,
    val audioUrl: String,
    val audioKind: ReplayAudioKind
) {
    val durationMs: Long get() = (endMs - startMs).coerceAtLeast(0L)
}

data class ReplayStationPage(
    val stations: List<ReplayStation>,
    val total: Int,
    val page: Int,
    val pageSize: Int
) {
    val hasMore: Boolean get() = pageSize > 0 && page * pageSize < total
}

enum class ReplayPlaybackStatus { IDLE, BUFFERING, PLAYING, PAUSED, ENDED, ERROR }

data class ReplayPlaybackState(
    val episodeKey: String? = null,
    val title: String = "",
    val stationName: String = "",
    val dayLabel: String = "",
    val timeLabel: String = "",
    val platform: ReplayPlatform? = null,
    val status: ReplayPlaybackStatus = ReplayPlaybackStatus.IDLE,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val error: String? = null,
    /** 本次从上次中断位置续播时的起点；null 表示从 0 开始。 */
    val resumedFromMs: Long? = null,
    /** 回放定时关闭剩余秒数；0 表示未设置。 */
    val sleepRemainingSec: Long = 0L
) {
    val isPlaying: Boolean get() = status == ReplayPlaybackStatus.PLAYING
    val isEngaged: Boolean get() = status != ReplayPlaybackStatus.IDLE
}

data class ReplayUiState(
    val platform: ReplayPlatform = ReplayPlatform.XIMALAYA,
    val stations: List<ReplayStation> = emptyList(),
    val stationsLoading: Boolean = false,
    val loadingMore: Boolean = false,
    val stationsError: String? = null,
    val canLoadMore: Boolean = false,
    val query: String = "",
    val selectedStation: ReplayStation? = null,
    val episodes: List<ReplayEpisode> = emptyList(),
    val episodesLoading: Boolean = false,
    val episodesError: String? = null,
    /** 从某个内置电台进入时为可用来源（通常 1 或 2 家）；全局目录浏览时为空。 */
    val focusedPlatforms: List<ReplayPlatform> = emptyList()
) {
    val visibleStations: List<ReplayStation>
        get() {
            val q = query.trim()
            if (q.isEmpty()) return stations
            return stations.filter {
                it.name.contains(q, ignoreCase = true) ||
                    it.category.contains(q, ignoreCase = true) ||
                    it.region.contains(q, ignoreCase = true)
            }
        }
}
