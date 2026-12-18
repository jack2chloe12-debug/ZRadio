package com.eric.zradio

import com.eric.zradio.data.CdnClusterClassifier
import com.eric.zradio.data.PinyinSearch
import com.eric.zradio.model.Station
import com.eric.zradio.model.StreamProtocol
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CdnClusterAndCleaningTest {

    @Test
    fun qingtingLhttpAliasesMapToSameElbCluster() {
        val c1 = CdnClusterClassifier.clusterId("http://lhttp.qingting.fm/live/4848/64k.mp3")
        val c2 = CdnClusterClassifier.clusterId("https://lhttp.qtfm.cn/live/4848/64k.mp3")
        val c3 = CdnClusterClassifier.clusterId("https://lhttp-hw.qtfm.cn/live/4848/64k.mp3")
        assertEquals("qingting-mp3-elb", c1)
        assertEquals(c1, c2)
        assertEquals(c1, c3)

        val hlsCluster = CdnClusterClassifier.clusterId("http://ls.qingting.fm/live/4848.m3u8")
        assertEquals("qingting-hls", hlsCluster)
    }

    @Test
    fun cleanAndPrioritizePromotesHlsAndCollapsesLhttpDuplicates() {
        val rawUrls = listOf(
            "https://lhttp.qtfm.cn/live/1259/64k.mp3",
            "https://lhttp.qingting.fm/live/1259/64k.mp3",
            "http://ls.qingting.fm/live/1259.m3u8",
            "http://live.xmcdn.com/live/252/64.m3u8"
        )
        val latencies = mapOf(
            "https://lhttp.qtfm.cn/live/1259/64k.mp3" to 2100L,
            "https://lhttp.qingting.fm/live/1259/64k.mp3" to 2800L,
            "http://ls.qingting.fm/live/1259.m3u8" to 96L,
            "http://live.xmcdn.com/live/252/64.m3u8" to 105L
        )

        val cleaned = CdnClusterClassifier.cleanAndPrioritize(rawUrls, "MP3", latencies)

        // Two duplicate lhttp mirrors must collapse into 1 fallback line; both HLS clusters kept first
        assertEquals(3, cleaned.size)
        assertEquals(StreamProtocol.HLS, cleaned[0].protocol)
        assertEquals("http://ls.qingting.fm/live/1259.m3u8", cleaned[0].url)
        assertEquals(StreamProtocol.HLS, cleaned[1].protocol)
        assertEquals("http://live.xmcdn.com/live/252/64.m3u8", cleaned[1].url)
        assertEquals(StreamProtocol.MP3, cleaned[2].protocol)
        assertTrue(cleaned[2].isLowPriorityElb)
    }

    @Test
    fun pinyinAndFrequencySearchMatchesStations() {
        val s = Station(
            id = 533,
            name = "广州新闻电台",
            group = "广州广播电视台",
            region = "中国大陆",
            category = "新闻",
            frequency = "FM 96.2",
            codec = "HLS"
        )
        assertTrue(PinyinSearch.matches(s, "广州"))
        assertTrue(PinyinSearch.matches(s, "gzxw"))
        assertTrue(PinyinSearch.matches(s, "962"))
        assertTrue(PinyinSearch.matches(s, "fm 96.2"))
        assertFalse(PinyinSearch.matches(s, "bjyy"))
    }
}
