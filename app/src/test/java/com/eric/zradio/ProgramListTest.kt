package com.eric.zradio

import com.eric.zradio.model.Program
import com.eric.zradio.model.ProgramList
import com.eric.zradio.model.ProgramSchedule
import com.eric.zradio.model.ProgramTiming
import com.eric.zradio.model.ScheduleLanes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ProgramListTest {

    @Test
    fun addKeepsSortedAndAssignsIds() {
        var list = ProgramList.add(emptyList(), "早间新闻", 1, 8 * 60 + 30)
        list = ProgramList.add(list, "晚间音乐", 2, 21 * 60)
        assertEquals(listOf(510, 1260), list.map { it.minuteOfDay })
        assertEquals(listOf(1, 2), list.map { it.id })
        assertEquals("08:30", list.first().timeLabel)
        assertEquals(Program.ALL_DAYS, list.first().daysMask)
    }

    @Test
    fun updateChangesOnlyThatProgram() {
        val list = ProgramList.add(ProgramList.add(emptyList(), "A", 1, 600), "B", 2, 700)
        val updated = ProgramList.update(list, 1, "A2", 3, 900, 0b0000101)
        assertEquals("A2", updated.first { it.id == 1 }.name)
        assertEquals(3, updated.first { it.id == 1 }.stationId)
        assertEquals(0b0000101, updated.first { it.id == 1 }.daysMask)
        assertEquals(2, updated.first { it.id == 2 }.stationId)
    }

    @Test
    fun jsonRoundTripDropsBadRows() {
        val json = """[{"id":1,"name":"早间","stationId":5,"minute":480,"days":5},{"id":2,"name":"","stationId":0,"minute":500},{"id":3,"name":"坏时间","stationId":5,"minute":2000}]"""
        val list = ProgramList.parse(json)
        assertEquals(1, list.size)
        assertEquals("08:00", list.first().timeLabel)
        assertEquals(5, list.first().daysMask)
        assertEquals(list, ProgramList.parse(ProgramList.toJson(list)))
    }

    @Test
    fun lanesDefaultAndRoundTrip() {
        val lanes = ScheduleLanes.parse("[]")
        assertEquals(1, lanes.size)
        val two = ScheduleLanes.add(lanes, "周末")
        assertEquals(2, two.size)
        assertEquals(two, ScheduleLanes.parse(ScheduleLanes.toJson(two)))
        assertEquals(1, ScheduleLanes.remove(two, two.last().id).size)
    }

    @Test
    fun programsKeepTheirLane() {
        val list = ProgramList.add(emptyList(), "", 1, 600, Program.ALL_DAYS, 2)
        assertEquals(2, list.first().laneId)
        assertEquals(2, ProgramList.parse(ProgramList.toJson(list)).first().laneId)
    }

    @Test
    fun parseTimeAccepts24HourOnly() {
        assertEquals(1170, ProgramList.parseTime("19:30"))
        assertEquals(0, ProgramList.parseTime("0:00"))
        assertNull(ProgramList.parseTime("24:00"))
        assertNull(ProgramList.parseTime("7:5"))
        assertNull(ProgramList.parseTime("abc"))
    }

    @Test
    fun weekdaysAndLabels() {
        val monday = ProgramList.add(emptyList(), "", 1, 600, 0b0000001)
        assertTrue(monday.first().occursOn(0))
        assertFalse(monday.first().occursOn(1))
        assertEquals(0, ProgramList.dayIndex(2))
        assertEquals(6, ProgramList.dayIndex(1))
        assertEquals("每天", ProgramList.daysLabel(Program.ALL_DAYS))
        assertEquals("一三", ProgramList.daysLabel(0b0000101))
    }

    @Test
    fun nextProgramFollowsDayFilter() {
        val mondayOnly = ProgramList.add(emptyList(), "周一", 1, 600, 0b0000001)
        val sundayOnly = ProgramList.add(mondayOnly, "周日", 2, 700, 0b1000000)
        val next = ProgramTiming.next(sundayOnly, at(day = 14, hour = 9))
        assertEquals("周一", next?.program?.name)
    }

    @Test
    fun nextUsesCalendarOrderAcrossDaysAndWrapsTheWeek() {
        val monday = Program(1, "Monday", 10, 8 * 60, 1)
        val tuesday = Program(2, "Tuesday", 20, 20 * 60, 2)
        val programs = listOf(monday, tuesday)
        assertEquals(tuesday, ProgramTiming.next(programs, at(14, 11))?.program)
        val afterTuesday = ProgramTiming.next(programs, at(15, 21))
        assertEquals(monday, afterTuesday?.program)
        assertEquals(at(21, 8).timeInMillis, afterTuesday?.atMillis)
    }

    @Test
    fun reminderAndAlarmAdvanceWhileCurrentMinuteCanStillDispatchOnce() {
        val first = Program(1, "First", 10, 11 * 60)
        val duplicate = Program(2, "Same minute", 20, 11 * 60)
        val later = Program(3, "Next", 30, 11 * 60 + 1)
        val programs = listOf(first, duplicate, later)
        assertEquals(first, ProgramTiming.next(programs, at(14, 10, 59, 59))?.program)
        val now = at(14, 11, 0, 30)
        val due = requireNotNull(ProgramTiming.due(programs, now))
        assertEquals(first, due.program)
        assertEquals(later, ProgramTiming.next(programs, now)?.program)
        assertTrue(ProgramTiming.canDispatch(due, due.key, emptySet(), Long.MIN_VALUE))
        assertFalse(ProgramTiming.canDispatch(due, due.key, setOf(due.key), Long.MIN_VALUE))
        assertFalse(ProgramTiming.canDispatch(due, due.key, emptySet(), now.timeInMillis))
        assertFalse(ProgramTiming.canDispatch(due, due.copy(program = duplicate).key, emptySet(), Long.MIN_VALUE))
        assertFalse(ProgramTiming.canDispatch(ProgramTiming.due(programs, at(14, 11, 1)), due.key, emptySet(), Long.MIN_VALUE))
    }

    @Test
    fun midnightFollowsTheRightWeekday() {
        val sunday = Program(1, "Sunday end", 10, 1439, 64)
        val monday = Program(2, "Monday start", 20, 0, 1)
        val programs = listOf(monday, sunday)
        assertEquals(monday, ProgramTiming.next(programs, at(13, 23, 59))?.program)
        assertEquals(monday, ProgramTiming.due(programs, at(14, 0))?.program)
    }

    @Test
    fun oldProgramsAndInvalidLaneUseTheDefaultWithoutEnablingAuto() {
        val json = """[{"id":61,"name":"Legacy","stationId":900001,"minute":360}]"""
        val schedule = ProgramSchedule.fromStored(json, "[]", 42, false)
        assertFalse(schedule.enabled)
        assertEquals(1, schedule.activeLaneId)
        assertEquals(Program(61, "Legacy", 900001, 360), schedule.activePrograms.single())
        assertTrue(schedule.copy(enabled = true).copy(activeLaneId = 2).enabled)
        assertTrue(schedule.copy(activeLaneId = 2).activePrograms.isEmpty())
    }

    private fun at(day: Int, hour: Int, minute: Int = 0, second: Int = 0): Calendar =
        Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai")).apply {
            clear()
            set(2026, Calendar.DECEMBER, day, hour, minute, second)
        }
}
