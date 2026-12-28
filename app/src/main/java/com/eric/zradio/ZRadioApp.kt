package com.eric.zradio

import android.app.Application
import com.eric.zradio.data.StationRepository
import com.eric.zradio.data.UserPreferences
import com.eric.zradio.diag.DiagLogger
import com.eric.zradio.player.RadioEngine
import com.eric.zradio.replay.ReplayController

class ZRadioApp : Application() {

    lateinit var preferences: UserPreferences
        private set
    lateinit var stationRepository: StationRepository
        private set
    lateinit var engine: RadioEngine
        private set
    lateinit var replayController: ReplayController
        private set

    override fun onCreate() {
        super.onCreate()
        DiagLogger.init(this)
        preferences = UserPreferences(this)
        stationRepository = StationRepository(this)
        engine = RadioEngine(this, preferences)
        replayController = ReplayController(this)

        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            DiagLogger.log("FATAL", "uncaught on ${thread.name}: ${throwable.stackTraceToString().take(1200)}")
            prevHandler?.uncaughtException(thread, throwable)
        }
    }
}
