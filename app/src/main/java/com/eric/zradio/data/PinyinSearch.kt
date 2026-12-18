package com.eric.zradio.data

import com.eric.zradio.model.Station
import java.nio.charset.Charset

/**
 * Lightweight zero-dependency Chinese pinyin-initial + keyword matcher using GB2312
 * first-level character boundaries (covers ~3,755 common Hanzi cleanly on Android JVM).
 */
object PinyinSearch {

    private val GBK: Charset? = runCatching { Charset.forName("GBK") }.getOrNull()

    // Standard GB2312 level-1 pinyin initial boundary table (area*100 + pos, offset by 0xA0)
    private val SEC_POS = intArrayOf(
        1601, 1637, 1833, 2078, 2274, 2302, 2433, 2594, 2787,
        3106, 3212, 3472, 3635, 3722, 3730, 3858, 4027, 4086,
        4390, 4558, 4684, 4925, 5249, 5590
    )
    private val INITIALS = charArrayOf(
        'a', 'b', 'c', 'd', 'e', 'f', 'g', 'h', 'j',
        'k', 'l', 'm', 'n', 'o', 'p', 'q', 'r', 's',
        't', 'w', 'x', 'y', 'z'
    )

    // Common broadcast-station characters outside GB2312 level-1 or multi-pronunciation overrides
    private val EXTRA_INITIALS = mapOf(
        '廣' to 'g', '東' to 'd', '臺' to 't', '灣' to 'w', '聲' to 's', '樂' to 'y',
        '網' to 'w', '電' to 'd', '視' to 's', '聞' to 'w', '經' to 'j', '濟' to 'j',
        '藝' to 'y', '華' to 'h', '語' to 'y', '綜' to 'z', '頻' to 'p', '線' to 'x',
        '飛' to 'f', '揚' to 'y', '寶' to 'b', '島' to 'd', '聯' to 'l', '國' to 'g',
        '際' to 'j', '開' to 'k', '車' to 'c', '閩' to 'm', '粵' to 'y', '滬' to 'h',
        '重' to 'c', '長' to 'c', '廈' to 'x', '瀋' to 's', '蘭' to 'l', '蘇' to 's'
    )

    fun initialsOf(text: String): String {
        if (text.isEmpty()) return ""
        val sb = StringBuilder(text.length)
        for (ch in text) {
            when {
                ch in 'a'..'z' || ch in '0'..'9' -> sb.append(ch)
                ch in 'A'..'Z' -> sb.append(ch.lowercaseChar())
                EXTRA_INITIALS.containsKey(ch) -> sb.append(EXTRA_INITIALS[ch])
                ch.code >= 0x4E00 -> {
                    val py = charInitial(ch)
                    if (py != null) sb.append(py)
                }
            }
        }
        return sb.toString()
    }

    private fun charInitial(ch: Char): Char? {
        val cs = GBK ?: return null
        val bytes = ch.toString().toByteArray(cs)
        if (bytes.size != 2) return null
        val b1 = (bytes[0].toInt() and 0xFF) - 0xA0
        val b2 = (bytes[1].toInt() and 0xFF) - 0xA0
        if (b1 < 16 || b1 > 55) return null
        val code = b1 * 100 + b2
        for (i in INITIALS.indices) {
            if (code >= SEC_POS[i] && code < SEC_POS[i + 1]) {
                return INITIALS[i]
            }
        }
        return null
    }

    fun matches(station: Station, rawQuery: String): Boolean {
        val q = rawQuery.trim().lowercase()
        if (q.isEmpty()) return true
        val haystack = "${station.name} ${station.frequency} ${station.group} ${station.category} ${station.region} ${station.codec}".lowercase()
        if (haystack.contains(q)) return true
        // Strip spaces/dots for frequency queries like "974" matching "FM 97.4"
        val compactFreq = station.frequency.lowercase().replace(" ", "").replace(".", "")
        val compactQ = q.replace(" ", "").replace(".", "")
        if (compactQ.isNotEmpty() && compactFreq.contains(compactQ)) return true
        // Pinyin initials match (e.g. "gzxw" -> 广州新闻电台, "zgzs" -> 中国之声)
        if (q.all { it in 'a'..'z' || it in '0'..'9' }) {
            val initName = initialsOf(station.name)
            if (initName.contains(q)) return true
            val initGroup = initialsOf(station.group)
            if (initGroup.contains(q)) return true
        }
        return false
    }
}
