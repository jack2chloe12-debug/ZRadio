package com.eric.zradio.replay

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * 回放数据源。只访问两家平台移动网页自己使用的公开接口，不带登录态、不下载媒体文件；
 * 媒体地址直接交给 Media3 流式播放。接口和签名属于非官方能力，源站调整后可能失效。
 */
class ReplayRepository(
    context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .callTimeout(20, TimeUnit.SECONDS)
        .build()
) {
    private val appContext = context.applicationContext

    suspend fun loadStations(platform: ReplayPlatform, page: Int, pageSize: Int = 30): ReplayStationPage =
        withContext(Dispatchers.IO) {
            when (platform) {
                ReplayPlatform.XIMALAYA -> {
                    val url = "https://m.ximalaya.com/radio-first-page-app/search" +
                        "?locationId=0&locationTypeId=0&pageNum=$page&pageSize=$pageSize&categoryId=0"
                    val text = getText(url, mapOf("Referer" to "https://m.ximalaya.com/radio"))
                    XimalayaReplayParser.parseStations(text)
                }
                ReplayPlatform.QINGTING -> {
                    val text = getText(
                        "https://webapi.qtfm.cn/api/mobile/radio/list/0/0",
                        mapOf("Referer" to "https://m.qtfm.cn/categories/5/")
                    )
                    val list = QingtingReplayParser.parseStations(text)
                    ReplayStationPage(list, list.size, 1, list.size.coerceAtLeast(1))
                }
            }
        }

    suspend fun loadEpisodes(
        station: ReplayStation,
        nowMs: Long = System.currentTimeMillis()
    ): List<ReplayEpisode> = withContext(Dispatchers.IO) {
        when (station.platform) {
            ReplayPlatform.XIMALAYA -> {
                val url = "https://m.ximalaya.com/radio-first-page-app/radio/getPlayPageInfo?radioId=${station.remoteId}"
                val text = getText(url, mapOf("Referer" to "https://m.ximalaya.com/radio/${station.remoteId}"))
                XimalayaReplayParser.parseEpisodes(text, station.key, nowMs)
            }
            ReplayPlatform.QINGTING -> {
                QingtingReplayParser.parseEpisodes(fetchQingtingScheduleJson(station.remoteId), qingtingMsiteId(), station.key, nowMs)
            }
        }
    }

    /**
     * 蜻蜓 FM 的回放地址按「分块边界」签名：分块粒度在服务端会重排，缓存的 URL 可能 404。
     * 点播放时拉一次最新节目单，找同一时段（或覆盖原开始时间的分块）重签地址，并解析出 HTTPS CDN 直链。
     * 找不到匹配分块或网络失败时回退到原 URL（已签好的旧地址在缓存期内往往仍可读）。
     */
    suspend fun resolveQingtingForPlay(target: ReplayEpisode): ReplayEpisode = withContext(Dispatchers.IO) {
        val channelId = target.stationKey.removePrefix("qingting:").substringBefore(":")
        val msite = qingtingMsiteId()
        val fresh = runCatching {
            QingtingReplayParser.parseEpisodes(fetchQingtingScheduleJson(channelId), msite, target.stationKey, System.currentTimeMillis())
        }.getOrDefault(emptyList())
        val exact = fresh.firstOrNull { it.key == target.key }
        val containing = fresh.firstOrNull { target.startMs >= it.startMs && target.startMs < it.endMs }
        val bestOverlap = fresh.filter { it.endMs > target.startMs && it.startMs < target.endMs }
            .maxByOrNull { (minOf(it.endMs, target.endMs) - maxOf(it.startMs, target.startMs)) }
        val picked = exact ?: containing ?: bestOverlap
        val candidateUrl = picked?.audioUrl ?: target.audioUrl
        val resolved = runCatching { resolveCdnUrl(candidateUrl, channelId, msite) }.getOrDefault(candidateUrl)
        target.copy(audioUrl = resolved)
    }

    /** 解析签名入口的 302 到 lcache CDN 直链，并升级为 https（lcache 已实测支持 https）。 */
    private fun resolveCdnUrl(signedUrl: String, channelId: String, msite: String): String {
        if (!signedUrl.startsWith("https://webapi.qtfm.cn/")) return signedUrl
        val client = client.newBuilder()
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .callTimeout(7, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()
        val req = Request.Builder()
            .url(signedUrl)
            .header("User-Agent", USER_AGENT)
            .header("Referer", "https://m.qtfm.cn/channels/$channelId/")
            .header("Cookie", "msite_id=$msite")
            .header("Range", "bytes=0-0")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            val loc = resp.header("Location")
            if (loc != null) {
                val upgraded = if (loc.startsWith("http://lcache.qtfm.cn/")) "https://lcache.qtfm.cn/" + loc.removePrefix("http://lcache.qtfm.cn/") else loc
                return upgraded
            }
            return signedUrl
        }
    }

    private fun fetchQingtingScheduleJson(channelId: String): String {
        val msite = qingtingMsiteId()
        return getText(
            "https://webapi.qtfm.cn/api/mobile/radio/channels/$channelId",
            mapOf(
                "Referer" to "https://m.qtfm.cn/channels/$channelId/",
                "Cookie" to "msite_id=$msite"
            )
        )
    }

    /**
     * 蜻蜓 FM 用 msite_id 参与回放 HMAC 签名；服务端只核对 URL 参数里的 msite_id 与签名一致，
     * 不要求必须是 HTML Set-Cookie 下发的值（已用本地随机 UUID 实测 302->206）。
     * 之前抓 HTML Set-Cookie 遇到 CDN 缓存页没有 msite_id 就抛错，导致蜻蜓整页不可用。
     */
    private fun qingtingMsiteId(): String {
        val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(KEY_MSITE, null)?.takeIf { it.isNotBlank() }?.let { return it }
        val fresh = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_MSITE, fresh).apply()
        return fresh
    }

    private fun getText(url: String, headers: Map<String, String>): String {
        val builder = Request.Builder()
            .url(url)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/json, text/plain, */*")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .get()
        headers.forEach { (k, v) -> builder.header(k, v) }
        client.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("源站返回 HTTP ${resp.code}")
            return resp.body?.string() ?: throw IOException("源站返回空响应")
        }
    }

    private companion object {
        const val PREFS_NAME = "zradio_replay_prefs"
        const val KEY_MSITE = "qt_msite_id"
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
    }
}
