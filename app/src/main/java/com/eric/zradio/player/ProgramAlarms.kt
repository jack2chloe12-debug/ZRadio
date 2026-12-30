package com.eric.zradio.player

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.eric.zradio.ZRadioApp
import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.model.ProgramOccurrence
import com.eric.zradio.model.ProgramTiming
import com.eric.zradio.replay.ReplayScheduleSwitchRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.UUID

/** Both alarm delivery and the in-process fallback use this playback gate. */
object ProgramAlarms {
    private const val PREFS = "schedule_alarms"
    private const val HANDLED = "handled_occurrences"
    private const val REQUEST = 4201
    const val ALARM_KEY = "program_occurrence"
    private const val SERVICE_TOKEN = "program_service_token"

    private val alarmLock = Mutex()
    private var lastManualActionAt = Long.MIN_VALUE
    private var lastManualActionElapsed = -60_000L
    private var pendingStart: Pair<String, String>? = null

    data class SwitchNotice(
        val stationId: Int,
        val stationName: String,
        val timeLabel: String,
        val startedAt: Long,
        val blockedByReplay: Boolean = false
    )

    private val _switchNotice = MutableStateFlow<SwitchNotice?>(null)
    val switchNotice = _switchNotice.asStateFlow()
    private val _pendingReplaySwitch = MutableStateFlow<ReplayScheduleSwitchRequest?>(null)
    val pendingReplaySwitch = _pendingReplaySwitch.asStateFlow()

    fun clearPendingReplaySwitch() { _pendingReplaySwitch.value = null }

    // Playback entry points call this on the main thread.
    fun noteManualAction() {
        lastManualActionAt = System.currentTimeMillis()
        lastManualActionElapsed = SystemClock.elapsedRealtime()
        _switchNotice.value = null
    }

    suspend fun reschedule(app: ZRadioApp) = alarmLock.withLock {
        val state = app.preferences.snapshotFlow.first().programSchedule()
        val am = app.getSystemService(AlarmManager::class.java) ?: return@withLock
        val intent = Intent(app, ScheduleReceiver::class.java)
        val next = if (state.enabled) ProgramTiming.next(state.activePrograms, Calendar.getInstance()) else null
        if (next == null) {
            PendingIntent.getBroadcast(app, REQUEST, intent, PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE)
                ?.let { am.cancel(it) }
            return@withLock
        }

        // Retain the existing PendingIntent identity so upgrade and edits replace the old alarm.
        val fire = PendingIntent.getBroadcast(
            app, REQUEST, intent.putExtra(ALARM_KEY, next.key),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || am.canScheduleExactAlarms()
        try {
            if (exact) {
                try {
                    am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atMillis, fire)
                } catch (_: SecurityException) {
                    am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atMillis, fire)
                    DiagLogger.log("SCHEDULE", "next ${next.key} exact=false (permission changed)")
                    return@withLock
                }
            } else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next.atMillis, fire)
            }
            DiagLogger.log("SCHEDULE", "next ${next.key} exact=$exact")
        } catch (e: RuntimeException) {
            DiagLogger.log("SCHEDULE", "could not arm ${next.key}: ${e.message}")
        }
    }

    suspend fun offerToService(app: ZRadioApp, key: String) {
        val state = app.preferences.snapshotFlow.first().programSchedule()
        val due = if (state.enabled) ProgramTiming.due(state.activePrograms, Calendar.getInstance()) else null
        if (!isEligible(app, due, key)) {
            DiagLogger.log("SCHEDULE", "ignored alarm $key (expired, superseded or handled)")
            return
        }
        if (pendingStart?.second == key) return

        val token = UUID.randomUUID().toString()
        pendingStart = token to key
        try {
            val intent = Intent(app, RadioPlaybackService::class.java)
                .setAction(RadioPlaybackService.ACTION_PLAY_SCHEDULED)
                .putExtra(SERVICE_TOKEN, token)
            ContextCompat.startForegroundService(app, intent)
        } catch (e: RuntimeException) {
            pendingStart = null
            DiagLogger.log("SCHEDULE", "background start denied $key: ${e.message}")
        }
    }

    fun takeServiceKey(intent: Intent): String? {
        val (token, key) = pendingStart ?: return null
        if (token != intent.getStringExtra(SERVICE_TOKEN)) return null
        pendingStart = null
        return key
    }

    suspend fun playIfDue(app: ZRadioApp, key: String): Boolean {
        val initial = app.preferences.snapshotFlow.first()
        val schedule = initial.programSchedule()
        val candidate = if (schedule.enabled) ProgramTiming.due(schedule.activePrograms, Calendar.getInstance()) else null
        if (candidate == null || !isEligible(app, candidate, key)) return false

        val station = withContext(Dispatchers.IO) {
            app.stationRepository.allStations(initial.customStationsJson, initial.blocked)
                .firstOrNull { it.id == candidate.program.stationId }
        }

        val latest = app.preferences.snapshotFlow.first()
        val current = latest.programSchedule()
        val due = if (current.enabled) ProgramTiming.due(current.activePrograms, Calendar.getInstance()) else null
        if (due == null || !isEligible(app, due, key)) return false
        if (latest.customStationsJson != initial.customStationsJson || latest.blocked != initial.blocked) return false

        val stored = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val handledThisMinute = stored.getStringSet(HANDLED, emptySet()).orEmpty()
            .filterTo(mutableSetOf()) { it.startsWith("${due.atMillis}:") }
        handledThisMinute.add(key)
        stored.edit().putStringSet(HANDLED, handledThisMinute).apply()

        if (station == null) {
            DiagLogger.log("SCHEDULE", "missing station ${due.program.stationId} for $key")
            return false
        }
        if (app.replayController.state.value.isEngaged) {
            val conflict = ReplayScheduleSwitchRequest(
                stationId = station.id,
                stationName = station.name,
                programName = due.program.name,
                timeLabel = due.program.timeLabel,
                dueKey = due.key
            )
            _pendingReplaySwitch.value = conflict
            _switchNotice.value = SwitchNotice(station.id, station.name, due.program.timeLabel, SystemClock.elapsedRealtime(), blockedByReplay = true)
            DiagLogger.log("SCHEDULE", "deferred while replaying $key -> ${station.name}")
            return false
        }
        val snapshot = app.engine.snapshot.value
        if (snapshot.station?.id == station.id && snapshot.isActive) return true
        _pendingReplaySwitch.value = null
        if (snapshot.station?.id == station.id) app.engine.resume() else app.engine.playStation(station)
        _switchNotice.value = SwitchNotice(station.id, station.name, due.program.timeLabel, SystemClock.elapsedRealtime())
        DiagLogger.log("SCHEDULE", "accepted $key -> ${station.name}")
        return true
    }

    private fun isEligible(app: ZRadioApp, due: ProgramOccurrence?, key: String): Boolean {
        if (due == null || due.key != key) return false
        val handled = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getStringSet(HANDLED, emptySet()).orEmpty()
        val manualAt = lastManualActionAt.takeIf {
            SystemClock.elapsedRealtime() - lastManualActionElapsed < 60_000L &&
                it <= System.currentTimeMillis()
        } ?: Long.MIN_VALUE
        return ProgramTiming.canDispatch(due, key, handled, manualAt)
    }
}
