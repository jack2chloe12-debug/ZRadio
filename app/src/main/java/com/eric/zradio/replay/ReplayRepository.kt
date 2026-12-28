package com.eric.zradio.replay

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 回放数据源。只访问两家平台移动网页自己使用的公开接口，不带登录态、不下载媒体文件；
 * 媒体地址直接交给 Media3 流式播放。接口和签名属于非官方能力，源站调整后可能失效。
 */
class ReplayRepository(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    @Volatile
    private var qingtingMsiteId: String? = null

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
                val msite = ensureQingtingMsite()
                val url = "https://webapi.qtfm.cn/api/mobile/radio/channels/${station.remoteId}"
                val text = getText(
                    url,
                    mapOf(
                        "Referer" to "https://m.qtfm.cn/channels/${station.remoteId}/",
                        "Cookie" to "msite_id=$msite"
                    )
                )
                QingtingReplayParser.parseEpisodes(text, msite, station.key, nowMs)
            }
        }
    }

    /** 蜻蜓 FM 用 msite_id 参与回放签名；该值由移动网页的 Set-Cookie 下发。 */
    @Synchronized
    private fun ensureQingtingMsite(): String {
        qingtingMsiteId?.let { return it }
        val request = Request.Builder()
            .url("https://m.qtfm.cn/categories/5/")
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml")
            .header("Accept-Language", "zh-CN,zh;q=0.9")
            .get()
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("蜻蜓FM页面返回 HTTP ${resp.code}")
            val msite = resp.headers("Set-Cookie")
                .firstNotNullOfOrNull { MSITE_RE.find(it)?.groupValues?.get(1) }
                ?: throw IOException("蜻蜓FM未下发 msite_id")
            resp.body?.string()
            qingtingMsiteId = msite
            return msite
        }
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
        const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Mobile Safari/537.36"
        val MSITE_RE = Regex("msite_id=([^;]+)")
    }
}
