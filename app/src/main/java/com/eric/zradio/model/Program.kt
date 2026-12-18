package com.eric.zradio.model

import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** One named schedule lane: its own list, only one lane is active at a time. */
data class ScheduleLane(
    val id: Int,
    val name: String
)

object ScheduleLanes {

    val DEFAULT = ScheduleLane(1, "默认线路")

    fun parse(json: String): List<ScheduleLane> = runCatching {
        val arr = JSONArray(json)
        val lanes = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optInt("id", 0)
            val name = o.optString("name").trim()
            if (id <= 0) null else ScheduleLane(id, name.ifBlank { "线路 " + id })
        }
        lanes.ifEmpty { listOf(DEFAULT) }
    }.getOrDefault(listOf(DEFAULT))

    fun toJson(list: List<ScheduleLane>): String = JSONArray().apply {
        list.forEach { put(JSONObject().put("id", it.id).put("name", it.name)) }
    }.toString()

    fun add(list: List<ScheduleLane>, name: String): List<ScheduleLane> {
        val id = (list.maxOfOrNull { it.id } ?: 0) + 1
        return list + ScheduleLane(id, name.trim().ifBlank { "线路 " + id })
    }

    fun rename(list: List<ScheduleLane>, id: Int, name: String): List<ScheduleLane> =
        list.map { if (it.id == id) it.copy(name = name.trim().ifBlank { it.name }) else it }

    fun remove(list: List<ScheduleLane>, id: Int): List<ScheduleLane> =
        list.filterNot { it.id == id }.ifEmpty { listOf(DEFAULT) }
}

/** One row of a lane's weekly schedule. Time is minutes since midnight. */
data class Program(
    val id: Int,
    val name: String,
    val stationId: Int,
    val minuteOfDay: Int,
    val daysMask: Int = ALL_DAYS,
    val laneId: Int = 1
) {
    val timeLabel: String
        get() = "%02d:%02d".format(minuteOfDay / 60, minuteOfDay % 60)

    /** dayIndex: 0 = Monday ... 6 = Sunday. */
    fun occursOn(dayIndex: Int): Boolean = daysMask and (1 shl dayIndex) != 0

    companion object {
        const val ALL_DAYS = 0b1111111
    }
}

/** Parsing and edits for the schedule kept as one JSON string in DataStore. */
object ProgramList {

    fun parse(json: String): List<Program> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val name = o.optString("name").trim()
            val stationId = o.optInt("stationId", 0)
            val minute = o.optInt("minute", -1)
            val days = o.optInt("days", Program.ALL_DAYS).let {
                if (it and Program.ALL_DAYS == 0) Program.ALL_DAYS else it and Program.ALL_DAYS
            }
            val lane = o.optInt("lane", 1).coerceAtLeast(1)
            if (stationId <= 0 || minute !in 0..1439) null
            else Program(o.optInt("id", i + 1), name, stationId, minute, days, lane)
        }.sortedBy { it.minuteOfDay }
    }.getOrDefault(emptyList())

    fun toJson(list: List<Program>): String = JSONArray().apply {
        list.sortedBy { it.minuteOfDay }.forEach { p ->
            put(
                JSONObject()
                    .put("id", p.id)
                    .put("name", p.name)
                    .put("stationId", p.stationId)
                    .put("minute", p.minuteOfDay)
                    .put("days", p.daysMask)
                    .put("lane", p.laneId)
            )
        }
    }.toString()

    fun add(
        list: List<Program>,
        name: String,
        stationId: Int,
        minuteOfDay: Int,
        daysMask: Int = Program.ALL_DAYS,
        laneId: Int = 1
    ): List<Program> {
        val nextId = (list.maxOfOrNull { it.id } ?: 0) + 1
        return (list + Program(
            nextId,
            name.trim(),
            stationId,
            minuteOfDay.coerceIn(0, 1439),
            normaliseDays(daysMask),
            laneId
        )).sortedBy { it.minuteOfDay }
    }

    fun remove(list: List<Program>, id: Int): List<Program> = list.filterNot { it.id == id }

    fun removeLane(list: List<Program>, laneId: Int): List<Program> = list.filterNot { it.laneId == laneId }

    fun update(
        list: List<Program>,
        id: Int,
        name: String,
        stationId: Int,
        minuteOfDay: Int,
        daysMask: Int
    ): List<Program> =
        list.map {
            if (it.id == id) it.copy(
                name = name.trim(),
                stationId = stationId,
                minuteOfDay = minuteOfDay.coerceIn(0, 1439),
                daysMask = normaliseDays(daysMask)
            ) else it
        }.sortedBy { it.minuteOfDay }

    /** "HH:mm" -> minutes, null when it is not a valid time. */
    fun parseTime(text: String): Int? {
        val m = Regex("^(\\d{1,2}):(\\d{2})$").find(text.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        return if (h in 0..23 && min in 0..59) h * 60 + min else null
    }

    fun dayIndex(dayOfWeek: Int): Int = (dayOfWeek + 5) % 7

    fun daysLabel(mask: Int): String {
        if (mask and Program.ALL_DAYS == Program.ALL_DAYS) return "每天"
        val names = listOf("一", "二", "三", "四", "五", "六", "日")
        return names.filterIndexed { i, _ -> mask and (1 shl i) != 0 }.joinToString("")
    }

    private fun normaliseDays(mask: Int): Int =
        mask.and(Program.ALL_DAYS).let { if (it == 0) Program.ALL_DAYS else it }
}


data class ProgramSchedule(
    val programs: List<Program> = emptyList(),
    val lanes: List<ScheduleLane> = listOf(ScheduleLanes.DEFAULT),
    val activeLaneId: Int = ScheduleLanes.DEFAULT.id,
    val enabled: Boolean = false
) {
    val activePrograms: List<Program> = programs.filter { it.laneId == activeLaneId }

    companion object {
        fun fromStored(programs: String, lanes: String, activeLaneId: Int, enabled: Boolean): ProgramSchedule {
            val parsedLanes = ScheduleLanes.parse(lanes)
            val active = parsedLanes.firstOrNull { it.id == activeLaneId } ?: parsedLanes.first()
            return ProgramSchedule(ProgramList.parse(programs), parsedLanes, active.id, enabled)
        }
    }
}

data class ProgramOccurrence(val program: Program, val atMillis: Long) {
    val key: String get() = "$atMillis:${program.laneId}:${program.id}:${program.stationId}"
}

object ProgramTiming {
    /** Stable order keeps the first saved item when multiple programmes share a minute. */
    fun next(programs: List<Program>, now: Calendar): ProgramOccurrence? {
        if (programs.isEmpty()) return null
        val byTime = programs.sortedBy { it.minuteOfDay }
        val day = now.clone() as Calendar
        for (offset in 0..7) {
            if (offset > 0) day.add(Calendar.DAY_OF_YEAR, 1)
            val dayIndex = ProgramList.dayIndex(day.get(Calendar.DAY_OF_WEEK))
            for (program in byTime) {
                if (!program.occursOn(dayIndex)) continue
                val at = (day.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, program.minuteOfDay / 60)
                    set(Calendar.MINUTE, program.minuteOfDay % 60)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                if (at.get(Calendar.HOUR_OF_DAY) * 60 + at.get(Calendar.MINUTE) != program.minuteOfDay) continue
                if (at.timeInMillis > now.timeInMillis) return ProgramOccurrence(program, at.timeInMillis)
            }
        }
        return null
    }

    fun due(programs: List<Program>, now: Calendar): ProgramOccurrence? {
        val justBeforeMinute = (now.clone() as Calendar).apply {
            timeInMillis -= get(Calendar.SECOND) * 1000L + get(Calendar.MILLISECOND) + 1L
        }
        return next(programs, justBeforeMinute)?.takeIf { it.atMillis <= now.timeInMillis }
    }

    fun canDispatch(
        due: ProgramOccurrence?,
        requestedKey: String,
        handledKeys: Set<String>,
        lastManualActionAt: Long
    ): Boolean = due != null && due.key == requestedKey &&
        requestedKey !in handledKeys && lastManualActionAt < due.atMillis
}
