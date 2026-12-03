package com.jericx.trainr.data.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.jericx.trainr.domain.time.Countdown

// Where the system hands the end of a countdown back when it kept the alarm
// itself, which it may do after the app's process is gone.
class TimerAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val countdown = Countdown.entries.firstOrNull { actionFor(it) == intent?.action } ?: return
        TimerNotification.show(context.applicationContext, countdown)
    }

    companion object {
        fun intentFor(context: Context, countdown: Countdown): Intent =
            Intent(context, TimerAlarmReceiver::class.java).setAction(actionFor(countdown))

        private fun actionFor(countdown: Countdown) = "com.jericx.trainr.timer.OVER.${countdown.name}"
    }
}
