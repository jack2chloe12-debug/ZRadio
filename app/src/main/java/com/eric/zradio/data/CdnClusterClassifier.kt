package com.eric.zradio.data

import com.eric.zradio.model.StreamLine
import com.eric.zradio.model.StreamProtocol
import java.net.URI

/**
 * Classifies stream URLs into protocol and real CDN clusters so that failover & racing
 * never mistake two aliases of the same broken ELB (e.g. lhttp.qtfm.cn + lhttp.qingting.fm)
 * for independent backup routes.
 */
object CdnClusterClassifier {

    private val QINGTING_LHTTP_RE = Regex("^lhttp(-hw)?\\.(qingting\\.fm|qtfm\\.cn)$", RegexOption.IGNORE_CASE)
    private val QINGTING_HLS_RE = Regex("^ls(-hw-ot)?\\.(qingting\\.fm|qtfm\\.cn)$", RegexOption.IGNORE_CASE)

    fun detectProtocol(url: String, stationCodecHint: String = ""): StreamProtocol {
        val low = url.lowercase()
        if (low.contains(".m3u8") || low.contains("/hls/") || low.contains("format=m3u8")) {
            return StreamProtocol.HLS
        }
        if (low.contains(".aac")) return StreamProtocol.AAC
        if (low.contains(".mp3")) return StreamProtocol.MP3
        if (low.contains("rcs.revma.com")) return StreamProtocol.AAC
        return when (stationCodecHint.uppercase()) {
            "HLS" -> StreamProtocol.HLS
            "AAC" -> StreamProtocol.AAC
            "MP3" -> StreamProtocol.MP3
            else -> StreamProtocol.OTHER
        }
    }

    fun isQingtingLhttp(url: String): Boolean {
        val host = extractHost(url)
        return QINGTING_LHTTP_RE.matches(host)
    }

    fun clusterId(url: String): String {
        val host = extractHost(url)
        if (host.isEmpty()) return "unknown"
        return when {
            QINGTING_LHTTP_RE.matches(host) -> "qingting-mp3-elb"
            QINGTING_HLS_RE.matches(host) -> "qingting-hls"
            host == "live.xmcdn.com" || host == "live.ximalaya.com" -> "ximalaya-hls"
            host.endsWith(".rcs.revma.com") -> "revma-aac"
            host == "ngcdn001.cnr.cn" -> "cnr-ngcdn-1"
            host == "ngcdn002.cnr.cn" -> "cnr-ngcdn-2"
            host == "satellitepull.cnr.cn" -> "cnr-satellite"
            host.endsWith(".myalicdn.com") -> "alicdn"
            else -> host
        }
    }

    fun clusterLabel(clusterId: String): String = when (clusterId) {
        "qingting-hls" -> "蜻蜓 HLS"
        "qingting-mp3-elb" -> "蜻蜓 MP3"
        "ximalaya-hls" -> "喜马拉雅 HLS"
        "cnr-ngcdn-1", "cnr-ngcdn-2" -> "央广直连"
        "cnr-satellite" -> "央广卫星源"
        "alicdn" -> "阿里云 CDN"
        "revma-aac" -> "Revma AAC"
        else -> clusterId.removePrefix("www.").take(20)
    }

    fun classify(url: String, stationCodecHint: String = ""): StreamLine {
        val proto = detectProtocol(url, stationCodecHint)
        val cid = clusterId(url)
        return StreamLine(
            url = url,
            protocol = proto,
            clusterId = cid,
            clusterLabel = clusterLabel(cid),
            isLowPriorityElb = isQingtingLhttp(url)
        )
    }

    /**
     * Deduplicates mirror aliases inside the same CDN cluster and sorts by protocol tier:
     * 0 = HLS (preferred), 1 = non-Qingting AAC/MP3 progressive, 2 = Qingting lhttp ELB fallback.
     */
    fun cleanAndPrioritize(
        urls: List<String>,
        stationCodecHint: String = "",
        latencyByUrlMs: Map<String, Long> = emptyMap()
    ): List<StreamLine> {
        val bestByCluster = LinkedHashMap<String, StreamLine>()
        for (raw in urls) {
            val u = raw.trim()
            if (u.length < 6 || (!u.startsWith("http://", true) && !u.startsWith("https://", true))) continue
            val line = classify(u, stationCodecHint)
            val key = if (line.isLowPriorityElb) {
                line.clusterId
            } else {
                // Keep distinct channels/paths on shared hosts, collapse http/https mirrors of same path
                "${line.clusterId}|${extractPath(u)}"
            }
            val existing = bestByCluster[key]
            if (existing == null) {
                bestByCluster[key] = line
            } else {
                val newLat = latencyByUrlMs[line.url] ?: Long.MAX_VALUE
                val oldLat = latencyByUrlMs[existing.url] ?: Long.MAX_VALUE
                val newHttpsBonus = if (line.url.startsWith("https://", true)) -150L else 0L
                val oldHttpsBonus = if (existing.url.startsWith("https://", true)) -150L else 0L
                if (newLat + newHttpsBonus < oldLat + oldHttpsBonus) {
                    bestByCluster[key] = line
                }
            }
        }
        return bestByCluster.values.sortedWith(
            compareBy<StreamLine>(
                { priorityTier(it) },
                { latencyByUrlMs[it.url] ?: 5000L },
                { if (it.url.startsWith("https://", true)) 0 else 1 }
            )
        )
    }

    fun priorityTier(line: StreamLine): Int = when {
        line.protocol == StreamProtocol.HLS -> 0
        !line.isLowPriorityElb -> 1
        else -> 2
    }

    fun extractHost(url: String): String = try {
        URI(url).host?.lowercase().orEmpty()
    } catch (_: Throwable) {
        ""
    }

    private fun extractPath(url: String): String = try {
        URI(url).path?.lowercase().orEmpty()
    } catch (_: Throwable) {
        ""
    }
}
