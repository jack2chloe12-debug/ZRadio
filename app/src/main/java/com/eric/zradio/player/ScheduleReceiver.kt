package com.eric.zradio.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.eric.zradio.ZRadioApp
import com.eric.zradio.diag.DiagLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class ScheduleReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as ZRadioApp
        val result = goAsync()
        CoroutineScope(Dispatchers.Main).launch {
            try {
                intent.getStringExtra(ProgramAlarms.ALARM_KEY)?.let { ProgramAlarms.offerToService(app, it) }
            } catch (e: Exception) {
                DiagLogger.log("SCHEDULE", "alarm delivery failed: ${e.message}")
            } finally {
                try {
                    ProgramAlarms.reschedule(app)
                } catch (e: Exception) {
                    DiagLogger.log("SCHEDULE", "reschedule failed: ${e.message}")
                } finally {
                    result.finish()
                }
            }
        }
    }
}
