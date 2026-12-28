package com.eric.zradio.replay

import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class ReplayDataException(message: String) : Exception(message)

internal fun normalizeHttps(url: String): String =
    if (url.startsWith("http://")) "https://" + url.removePrefix("http://") else url

private fun JSONObject.cleanString(key: String): String {
    val v = opt(key)
    return if (v == null || v == JSONObject.NULL) "" else v.toString().trim()
}

private fun formatLocalHm(epochMs: Long): String {
    val c = Calendar.getInstance()
    c.timeInMillis = epochMs
    return String.format(Locale.ROOT, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

/**
 * 喜马拉雅手机网页的电台接口解析（非官方开放平台）。
 * 电台目录：/radio-first-page-app/search；节目单及历史播放地址：/radio-first-page-app/radio/getPlayPageInfo。
 */
object XimalayaReplayParser {

    fun parseStations(json: String): ReplayStationPage {
        val root = JSONObject(json)
        val ret = root.optInt("ret", -1)
        if (ret != 0) throw ReplayDataException("喜马拉雅接口返回 ret=$ret ${root.cleanString("msg")}".trim())
        val data = root.optJSONObject("data") ?: throw ReplayDataException("喜马拉雅目录缺少 data")
        val arr = data.optJSONArray("radios") ?: JSONArray()
        val stations = ArrayList<ReplayStation>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("id", 0L)
            val name = o.cleanString("name")
            if (id <= 0L || name.isEmpty()) continue
            val cover = o.cleanString("coverLarge").ifBlank { o.cleanString("coverSmall") }
            stations.add(
                ReplayStation(
                    key = "ximalaya:$id",
                    platform = ReplayPlatform.XIMALAYA,
                    remoteId = id.toString(),
                    name = name,
                    category = o.cleanString("categoryName"),
                    coverUrl = normalizeHttps(cover)
                )
            )
        }
        val page = data.optInt("pageNum", 1).coerceAtLeast(1)
        val pageSize = data.optInt("pageSize", 30).takeIf { it > 0 } ?: 30
        val total = data.optInt("total", stations.size).coerceAtLeast(stations.size)
        return ReplayStationPage(stations, total, page, pageSize)
    }

    /**
     * 只产出已结束且有历史播放地址的节目；todayPrograms 中尚未结束的时段会被过滤。
     * 历史地址形如 https://live.ximalaya.com/radio-first-page-app/history/{streamId}/64.m3u8?start=..&end=..
     * 该 m3u8 是带 #EXT-X-ENDLIST 的点播列表，可直接交给 Media3 HLS。
     */
    fun parseEpisodes(json: String, stationKey: String, nowMs: Long): List<ReplayEpisode> {
        val root = JSONObject(json)
        val ret = root.optInt("ret", -1)
        if (ret != 0) throw ReplayDataException("喜马拉雅节目接口返回 ret=$ret ${root.cleanString("msg")}".trim())
        val data = root.optJSONObject("data") ?: return emptyList()
        val out = ArrayList<ReplayEpisode>()
        val groups = listOf("yesterdayPrograms" to "昨天", "todayPrograms" to "今天")
        for ((field, dayLabel) in groups) {
            val arr = data.optJSONArray(field) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val dto = o.optJSONObject("radioPlayUrlDTO") ?: continue
                val rawUrl = dto.cleanString("aac64").ifBlank { dto.cleanString("aac24") }
                if (rawUrl.isEmpty()) continue
                val url = normalizeHttps(rawUrl)
                val startMs = queryLong(url, "start") ?: continue
                val endMs = queryLong(url, "end") ?: continue
                if (endMs <= startMs || endMs > nowMs) continue
                val scheduledId = o.optLong("programScheduledId", o.optLong("id", i.toLong()))
                val title = o.cleanString("name").ifBlank { "未命名节目" }
                val startLabel = o.cleanString("startTime").ifBlank { formatLocalHm(startMs) }
                val endLabel = o.cleanString("endTime").ifBlank { formatLocalHm(endMs) }
                out.add(
                    ReplayEpisode(
                        key = "ximalaya:$scheduledId:$startMs",
                        stationKey = stationKey,
                        platform = ReplayPlatform.XIMALAYA,
                        title = title,
                        dayLabel = dayLabel,
                        timeLabel = "$startLabel–$endLabel",
                        startMs = startMs,
                        endMs = endMs,
                        audioUrl = url,
                        audioKind = ReplayAudioKind.HLS
                    )
                )
            }
        }
        return out.sortedWith(compareBy<ReplayEpisode> { it.startMs })
    }

    private fun queryLong(url: String, key: String): Long? =
        Regex("[?&]" + Regex.escape(key) + "=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()
}

/**
 * 蜻蜓 FM 移动网页的公开接口解析。回放文件地址由网页播放器同款算法生成：
 * HMAC-MD5(key = 网页播放器内置常量, message = channelId + date + startTime + endTime + msite_id)。
 * msite_id 由 m.qtfm.cn 下发；接口非官方、可能随时调整，仅用于实验分支。
 */
object QingtingReplayParser {
    private const val WEB_MD5_KEY = "z4ja1a8&@9^2"
    private const val WEBAPI = "https://webapi.qtfm.cn"
    private const val MEDIA_PATH = "/media/live"

    fun parseStations(json: String): List<ReplayStation> {
        val root = JSONObject(json)
        val arr = root.optJSONArray("radioList") ?: throw ReplayDataException("蜻蜓FM目录缺少 radioList")
        val out = ArrayList<ReplayStation>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optLong("content_id", 0L)
            val name = o.cleanString("title")
            if (id <= 0L || name.isEmpty()) continue
            val category = o.optJSONArray("categories")?.optJSONObject(0)?.cleanString("title").orEmpty()
            val region = o.optJSONObject("region")?.cleanString("title").orEmpty()
            out.add(
                ReplayStation(
                    key = "qingting:$id",
                    platform = ReplayPlatform.QINGTING,
                    remoteId = id.toString(),
                    name = name,
                    category = category,
                    region = region,
                    coverUrl = normalizeHttps(o.cleanString("cover"))
                )
            )
        }
        return out
    }

    fun sign(channelId: String, date: String, startTime: String, endTime: String, msiteId: String): String {
        val mac = Mac.getInstance("HmacMD5")
        mac.init(SecretKeySpec(WEB_MD5_KEY.toByteArray(Charsets.UTF_8), "HmacMD5"))
        val bytes = mac.doFinal((channelId + date + startTime + endTime + msiteId).toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { String.format(Locale.ROOT, "%02x", it.toInt() and 0xff) }
    }

    fun audioUrl(channelId: String, date: String, startTime: String, endTime: String, msiteId: String): String {
        val sig = sign(channelId, date, startTime, endTime, msiteId)
        return "$WEBAPI$MEDIA_PATH/$channelId/$date/$startTime/$endTime/$sig.m4a?msite_id=$msiteId"
    }

    /** playBill 只含昨天/今天/明天；这里只保留已经结束的昨天/今天时段。 */
    fun parseEpisodes(json: String, msiteId: String, stationKey: String, nowMs: Long): List<ReplayEpisode> {
        if (msiteId.isBlank()) throw ReplayDataException("蜻蜓FM缺少 msite_id")
        val root = JSONObject(json)
        val playBill = root.optJSONObject("playBill") ?: throw ReplayDataException("蜻蜓FM未返回节目单")
        val out = ArrayList<ReplayEpisode>()
        for ((field, dayLabel) in listOf("yesterday" to "昨天", "today" to "今天")) {
            val arr = playBill.optJSONArray(field) ?: continue
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val m = o.optJSONObject("mediaParams") ?: continue
                val channelId = m.optLong("channelId", 0L)
                val date = m.cleanString("date")
                val startTime = m.cleanString("startTime")
                val endTime = m.cleanString("endTime")
                if (channelId <= 0L || date.isEmpty() || startTime.isEmpty() || endTime.isEmpty()) continue
                val startMs = parseIsoUtc(o.cleanString("startTime")) ?: continue
                val endMs = parseIsoUtc(o.cleanString("endTime")) ?: continue
                if (endMs <= startMs || endMs > nowMs) continue
                val title = o.cleanString("title").ifBlank { o.cleanString("broadcasterNames") }.ifBlank { "未命名节目" }
                val id = channelId.toString()
                out.add(
                    ReplayEpisode(
                        key = "qingting:$id:$date:$startTime:$endTime",
                        stationKey = stationKey,
                        platform = ReplayPlatform.QINGTING,
                        title = title,
                        dayLabel = dayLabel,
                        timeLabel = formatSlotTime(startTime) + "–" + formatSlotTime(endTime),
                        startMs = startMs,
                        endMs = endMs,
                        audioUrl = audioUrl(id, date, startTime, endTime, msiteId),
                        audioKind = ReplayAudioKind.PROGRESSIVE
                    )
                )
            }
        }
        return out.sortedWith(compareBy<ReplayEpisode> { it.startMs })
    }

    private fun formatSlotTime(raw: String): String =
        if (raw.length >= 4) raw.substring(0, 2) + ":" + raw.substring(2, 4) else raw

    private fun parseIsoUtc(raw: String): Long? = runCatching {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        fmt.isLenient = false
        fmt.parse(raw)?.time ?: throw IllegalArgumentException("bad date")
    }.getOrNull()
}
