package com.eric.zradio.data

import android.content.Context
import com.eric.zradio.model.Station
import com.eric.zradio.model.StationTab
import org.json.JSONArray
import org.json.JSONObject

class StationRepository(private val context: Context) {

    private val builtInStations by lazy {
        val source = context.assets.open("stations_v2.json").bufferedReader(Charsets.UTF_8)
        parseStationsJson(source.use { it.readText() }, isCustom = false)
    }

    private data class Catalog(val customJson: String, val blocked: Set<Int>, val stations: List<Station>)
    private var cachedCatalog: Catalog? = null

    @Synchronized
    fun allStations(customJson: String, blocked: Set<Int>): List<Station> {
        cachedCatalog?.let {
            if (it.customJson == customJson && it.blocked == blocked) return it.stations
        }
        val customs = runCatching { parseStationsJson(customJson, isCustom = true) }
            .getOrDefault(emptyList())
        val stations = (customs + builtInStations).filter { it.id !in blocked && !isAdult(it) }
        cachedCatalog = Catalog(customJson, blocked, stations)
        return stations
    }

    fun filterStations(
        all: List<Station>,
        tab: StationTab,
        category: String,
        query: String,
        favorites: List<Int>,
        history: List<Int>
    ): List<Station> {
        val filtered = stationsForTab(all, tab, favorites, history).filter { s ->
            (category == "全部" || s.category == category) && PinyinSearch.matches(s, query)
        }
        if (tab == StationTab.FAVORITES || tab == StationTab.RECENT || favorites.isEmpty()) return filtered
        val rank = favorites.withIndex().associate { it.value to it.index }
        return filtered.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }

    fun countStations(all: List<Station>, favorites: List<Int>, history: List<Int>): Map<StationTab, Int> =
        StationTab.entries.associateWith { stationsForTab(all, it, favorites, history).size }

    private fun stationsForTab(
        all: List<Station>,
        tab: StationTab,
        favorites: List<Int>,
        history: List<Int>
    ): List<Station> = when (tab) {
        StationTab.FAVORITES -> all.associateBy { it.id }.let { byId -> favorites.mapNotNull(byId::get) }
        StationTab.RECENT -> all.associateBy { it.id }.let { byId -> history.mapNotNull(byId::get) }
        StationTab.CUSTOM -> all.filter { it.isCustom }
        StationTab.MAINLAND -> all.filter { it.region == "中国大陆" }
        StationTab.HKMO -> all.filter { it.region == "香港" || it.region == "澳门" }
        StationTab.TAIWAN -> all.filter { it.region == "台湾" || it.region == "台湾地区" }
        StationTab.OVERSEAS -> all.filter { it.region == "海外" }
        StationTab.ALL -> all
    }

    companion object {
        private val ADULT_RE = Regex(
            "(sex|porn|adult|18\\+|xxx|erotic|fetish|nsfw|成人|色情|情色|三级)",
            RegexOption.IGNORE_CASE
        )

        fun isAdult(s: Station): Boolean =
            ADULT_RE.containsMatchIn(s.name) || ADULT_RE.containsMatchIn(s.group)

        fun parseStationsJson(json: String, isCustom: Boolean): List<Station> {
            val trimmed = json.trim()
            if (trimmed.isEmpty()) return emptyList()
            val arr: JSONArray = when {
                trimmed.startsWith("{") -> {
                    val root = JSONObject(trimmed)
                    root.optJSONArray("s") ?: root.optJSONArray("stations") ?: return emptyList()
                }
                trimmed.startsWith("[") -> JSONArray(trimmed)
                else -> return emptyList()
            }
            val result = ArrayList<Station>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = if (o.has("i")) o.optInt("i") else o.optInt("id", i + 1)
                val name = o.optString("n", o.optString("name", "")).trim()
                if (name.isEmpty()) continue
                val codecHint = o.optString("co", o.optString("codec", ""))
                val la = o.optJSONArray("l") ?: o.optJSONArray("lines")
                val rawUrls = mutableListOf<String>()
                if (la != null) {
                    for (j in 0 until la.length()) {
                        val u = la.optString(j, "").trim()
                        if (u.length > 5) rawUrls.add(u)
                    }
                } else {
                    val single = o.optString("url", o.optString("stream", "")).trim()
                    if (single.length > 5) rawUrls.add(single)
                }
                if (rawUrls.isEmpty()) continue
                // Preserve pre-sorted order from stations_v2.json while classifying each line
                val lines = rawUrls.map { CdnClusterClassifier.classify(it, codecHint) }
                result.add(
                    Station(
                        id = id,
                        name = name,
                        group = o.optString("g", o.optString("group", "")),
                        region = o.optString("r", o.optString("region", "中国大陆")),
                        category = o.optString("c", o.optString("category", "综合")),
                        frequency = o.optString("f", o.optString("frequency", "")),
                        codec = codecHint.ifBlank { lines.first().protocol.badge },
                        gainDb = o.optDouble("gn", o.optDouble("gainDb", 0.0)).toFloat(),
                        lines = lines,
                        isCustom = isCustom
                    )
                )
            }
            return result
        }
    }
}
