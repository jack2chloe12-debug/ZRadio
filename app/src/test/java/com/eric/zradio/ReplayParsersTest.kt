package com.eric.zradio

import com.eric.zradio.replay.QingtingReplayParser
import com.eric.zradio.replay.ReplayAudioKind
import com.eric.zradio.replay.ReplayPlatform
import com.eric.zradio.replay.XimalayaReplayParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplayParsersTest {

    @Test
    fun ximalayaDirectoryParsesAndPaginates() {
        val json = """
            {"ret":0,"data":{"total":300,"pageNum":1,"pageSize":30,"radios":[
              {"id":1789,"name":"北京新闻广播","categoryName":"新闻台","coverLarge":"http://imagev2.xmcdn.com/a.jpg","coverSmall":"http://imagev2.xmcdn.com/s.jpg"},
              {"id":1011,"name":"清晨音乐台","categoryName":null},
              {"id":0,"name":"无效台"}
            ]}}
        """.trimIndent()
        val page = XimalayaReplayParser.parseStations(json)
        assertEquals(300, page.total)
        assertEquals(2, page.stations.size)
        assertTrue(page.hasMore)
        assertEquals("ximalaya:1789", page.stations[0].key)
        assertEquals(ReplayPlatform.XIMALAYA, page.stations[0].platform)
        assertEquals("新闻台", page.stations[0].category)
        assertTrue(page.stations[0].coverUrl.startsWith("https://"))
        assertEquals("", page.stations[1].category)
        assertFalse(com.eric.zradio.replay.ReplayStationPage(emptyList(), 30, 1, 30).hasMore)
    }

    @Test
    fun ximalayaHistoryOnlyKeepsFinishedProgramsWithPlayableDto() {
        val json = """
            {"ret":0,"data":{
              "yesterdayPrograms":[
                {"id":194782,"programScheduledId":517049,"name":"大城小事（重播）","startTime":"00:00","endTime":"01:00",
                 "radioPlayUrlDTO":{"aac24":"http://live.ximalaya.com/radio-first-page-app/history/1994/24.m3u8?start=1798300800000&end=1798304400000",
                   "aac64":"http://live.ximalaya.com/radio-first-page-app/history/1994/64.m3u8?start=1798300800000&end=1798304400000"}},
                {"id":2,"name":"没有回放地址","startTime":"01:00","endTime":"02:00"}
              ],
              "todayPrograms":[
                {"id":194782,"programScheduledId":514829,"name":"大城小事（重播）","startTime":"00:00","endTime":"01:00",
                 "radioPlayUrlDTO":{"aac64":"http://live.ximalaya.com/radio-first-page-app/history/1994/64.m3u8?start=1798387200000&end=1798390800000"}}
              ]
            }}
        """.trimIndent()
        // 今天 00:30：今天的 00:00-01:00 仍在直播中，不应出现在回放列表。
        val duringShow = XimalayaReplayParser.parseEpisodes(json, "ximalaya:1789", 1798389000000L)
        assertEquals(1, duringShow.size)
        val ep = duringShow[0]
        assertEquals("大城小事（重播）", ep.title)
        assertEquals("昨天", ep.dayLabel)
        assertEquals("00:00–01:00", ep.timeLabel)
        assertEquals(1798300800000L, ep.startMs)
        assertEquals(1798304400000L, ep.endMs)
        assertEquals(3600000L, ep.durationMs)
        assertEquals(ReplayAudioKind.HLS, ep.audioKind)
        assertTrue(ep.audioUrl.startsWith("https://live.ximalaya.com/radio-first-page-app/history/1994/64.m3u8?"))
        assertEquals("ximalaya:517049:1798300800000", ep.key)

        val afterShow = XimalayaReplayParser.parseEpisodes(json, "ximalaya:1789", 1798390800001L)
        assertEquals(2, afterShow.size)
        assertEquals("今天", afterShow.last().dayLabel)
        assertEquals("ximalaya:1789", afterShow.last().stationKey)
    }

    @Test
    fun qingtingDirectoryParses() {
        val json = """
            {"radioList":[{"content_id":4804,"title":"怀集音乐之声","cover":"http://pic.qtfm.cn/a.png",
              "categories":[{"id":442,"title":"音乐台"}],"region":{"id":407,"title":"网络台"}}]}
        """.trimIndent()
        val list = QingtingReplayParser.parseStations(json)
        assertEquals(1, list.size)
        val station = list[0]
        assertEquals("qingting:4804", station.key)
        assertEquals(ReplayPlatform.QINGTING, station.platform)
        assertEquals("4804", station.remoteId)
        assertEquals("音乐台", station.category)
        assertEquals("网络台", station.region)
        assertEquals("音乐台 · 网络台", station.subtitle)
        assertTrue(station.coverUrl.startsWith("https://"))
    }

    @Test
    fun qingtingReplayUrlMatchesPublicWebPlayerVector() {
        val msite = "aeb44732-cecd-4e7b-826f-e92f5a29b083"
        // 实测向量：网页播放器对 4804/20261227/000000-010000 生成的签名。
        val expectedSig = "1a27ad7f6d04c2d0df11d3b528bc70af"
        assertEquals(expectedSig, QingtingReplayParser.sign("4804", "20261227", "000000", "010000", msite))
        assertEquals(
            "https://webapi.qtfm.cn/media/live/4804/20261227/000000/010000/$expectedSig.m4a?msite_id=$msite",
            QingtingReplayParser.audioUrl("4804", "20261227", "000000", "010000", msite)
        )
    }

    @Test
    fun qingtingScheduleOnlyKeepsFinishedYesterdayAndToday() {
        val json = """
            {"channelInfo":{"name":"怀集音乐之声"},"playBill":{
              "yesterday":[
                {"title":"（都市夜归人）","startTime":"2026-12-26T16:00:00.000Z","endTime":"2026-12-26T17:00:00.000Z","programId":15020952,
                 "mediaParams":{"channelId":4804,"date":"20261227","startTime":"000000","endTime":"010000"}},
                {"title":"缺字段","startTime":"2026-12-26T17:00:00.000Z","endTime":"2026-12-26T18:00:00.000Z"}
              ],
              "today":[
                {"title":"晚安怀集","startTime":"2026-12-27T16:00:00.000Z","endTime":"2026-12-27T17:00:00.000Z","programId":15020955,
                 "mediaParams":{"channelId":4804,"date":"20261228","startTime":"000000","endTime":"010000"}}
              ],
              "tomorrow":[{"title":"明天的节目","startTime":"2026-12-28T16:00:00.000Z","endTime":"2026-12-28T17:00:00.000Z",
                 "mediaParams":{"channelId":4804,"date":"20261229","startTime":"000000","endTime":"010000"}}]
            }}
        """.trimIndent()
        val msite = "aeb44732-cecd-4e7b-826f-e92f5a29b083"
        // 今天 00:30：今天的 00:00-01:00 尚未结束，只返回昨天。
        val duringShow = QingtingReplayParser.parseEpisodes(json, msite, "qingting:4804", 1798389000000L)
        assertEquals(1, duringShow.size)
        val ep = duringShow[0]
        assertEquals("（都市夜归人）", ep.title)
        assertEquals("昨天", ep.dayLabel)
        assertEquals("00:00–01:00", ep.timeLabel)
        assertEquals(1798300800000L, ep.startMs)
        assertEquals(1798304400000L, ep.endMs)
        assertEquals(ReplayAudioKind.PROGRESSIVE, ep.audioKind)
        assertEquals("qingting:4804:20261227:000000:010000", ep.key)
        assertTrue(ep.audioUrl.startsWith("https://webapi.qtfm.cn/media/live/4804/20261227/000000/010000/"))
        assertTrue(ep.audioUrl.endsWith(".m4a?msite_id=$msite"))

        val afterShow = QingtingReplayParser.parseEpisodes(json, msite, "qingting:4804", 1798390800001L)
        assertEquals(2, afterShow.size)
        assertEquals("今天", afterShow.last().dayLabel)
        assertEquals("晚安怀集", afterShow.last().title)
        assertEquals(1798387200000L, afterShow.last().startMs)
    }
}
