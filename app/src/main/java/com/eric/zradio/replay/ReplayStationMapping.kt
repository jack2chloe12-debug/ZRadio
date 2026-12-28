package com.eric.zradio.replay

import android.content.Context
import org.json.JSONObject

/** 一个 ZRadio 内置电台在某家外部平台上的回放身份。remoteId 是外部平台的稳定数字 ID，不按名字在运行时猜。 */
data class ReplaySourceRef(
    val platform: ReplayPlatform,
    val remoteId: String,
    val name: String,
    val category: String = "",
    val region: String = "",
    val match: String = ""
) {
    val key: String
        get() = when (platform) {
            ReplayPlatform.XIMALAYA -> "ximalaya:$remoteId"
            ReplayPlatform.QINGTING -> "qingting:$remoteId"
        }

    fun toReplayStation(): ReplayStation = ReplayStation(
        key = key,
        platform = platform,
        remoteId = remoteId,
        name = name,
        category = category,
        region = region
    )
}

/** 解析离线核对过的对应表；格式见 assets/replay_station_map.json。 */
object ReplayStationMapping {
    fun parse(json: String): Map<Int, List<ReplaySourceRef>> {
        val root = JSONObject(json)
        val mappings = root.optJSONObject("mappings") ?: return emptyMap()
        val out = LinkedHashMap<Int, List<ReplaySourceRef>>()
        val keys = mappings.keys()
        while (keys.hasNext()) {
            val zid = keys.next().toIntOrNull() ?: continue
            val entry = mappings.optJSONObject(zid.toString()) ?: continue
            val arr = entry.optJSONArray("sources") ?: continue
            val refs = ArrayList<ReplaySourceRef>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val platform = when (o.optString("platform")) {
                    "ximalaya" -> ReplayPlatform.XIMALAYA
                    "qingting" -> ReplayPlatform.QINGTING
                    else -> continue
                }
                val remoteId = o.optString("remoteId").trim()
                val name = o.optString("name").trim()
                if (remoteId.isEmpty() || remoteId.any { !it.isDigit() } || name.isEmpty()) continue
                refs.add(
                    ReplaySourceRef(
                        platform = platform,
                        remoteId = remoteId,
                        name = name,
                        category = o.optString("category").trim(),
                        region = o.optString("region").trim(),
                        match = o.optString("match").trim()
                    )
                )
            }
            if (refs.isNotEmpty()) out[zid] = refs
        }
        return out
    }
}

class ReplayMappingStore(context: Context) {
    private val appContext = context.applicationContext

    val links: Map<Int, List<ReplaySourceRef>> by lazy {
        runCatching {
            val text = appContext.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
            ReplayStationMapping.parse(text)
        }.getOrDefault(emptyMap())
    }

    private companion object {
        const val ASSET_NAME = "replay_station_map.json"
    }
}
