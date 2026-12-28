package com.eric.zradio

import com.eric.zradio.replay.ReplayPlatform
import com.eric.zradio.replay.ReplayStationMapping
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ReplayStationMappingTest {

    @Test
    fun parsesSourceRefsAndSkipsBadRows() {
        val json = """
            {"version":1,"mappings":{
              "38":{"zradioName":"北京新闻广播","sources":[
                {"platform":"ximalaya","remoteId":"1789","name":"北京新闻广播","category":"新闻台","match":"canonical"},
                {"platform":"qingting","remoteId":"339","name":"北京新闻广播","category":"资讯台","region":"北京","match":"canonical"},
                {"platform":"unknown","remoteId":"1","name":"x"},
                {"platform":"ximalaya","remoteId":"abc","name":"x"}
              ]},
              "bad":{"sources":[]}
            }}
        """.trimIndent()
        val map = ReplayStationMapping.parse(json)
        assertEquals(1, map.size)
        val refs = map.getValue(38)
        assertEquals(2, refs.size)
        assertEquals(ReplayPlatform.XIMALAYA, refs[0].platform)
        assertEquals("1789", refs[0].remoteId)
        assertEquals("ximalaya:1789", refs[0].key)
        assertEquals("北京新闻广播", refs[0].toReplayStation().name)
        assertEquals(ReplayPlatform.QINGTING, refs[1].platform)
        assertEquals("北京", refs[1].region)
        assertEquals("qingting:339", refs[1].key)
    }

    @Test
    fun shippedMappingAssetCoversBothPlatforms() {
        val file = listOf(File("src/main/assets/replay_station_map.json"), File("app/src/main/assets/replay_station_map.json"))
            .firstOrNull { it.exists() }
        assertTrue("replay_station_map.json not found from ${File(".").absolutePath}", file != null)
        val map = ReplayStationMapping.parse(file!!.readText())
        assertEquals(228, map.size)
        val beijingNews = map.getValue(38)
        assertTrue(beijingNews.any { it.platform == ReplayPlatform.XIMALAYA && it.remoteId == "1789" })
        assertTrue(beijingNews.any { it.platform == ReplayPlatform.QINGTING && it.remoteId == "339" })
        val xmCount = map.values.count { refs -> refs.any { it.platform == ReplayPlatform.XIMALAYA } }
        val qtCount = map.values.count { refs -> refs.any { it.platform == ReplayPlatform.QINGTING } }
        assertTrue(xmCount >= 100)
        assertTrue(qtCount >= 150)
        assertTrue(map.values.flatMap { it }.all { it.remoteId.isNotBlank() && it.name.isNotBlank() })
    }
}
