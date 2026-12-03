package com.jericx.trainr.data.alerts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import com.jericx.trainr.domain.time.Countdown
import com.jericx.trainr.domain.time.TimerAlarm

// The end of a countdown, handed to the system to keep: the app's own count
// stops when the phone sleeps, and the system's does not.
//
// An alarm that outlives the app needs the person's leave on Android 14 and
// later, and is given by default before that. Without it the alarm is one the
// system drops once the app is out of use, which still covers the case this is
// for: the phone locked on the workout, down beside the bench.
class TimerAlarmScheduler(private val context: Context) : TimerAlarm {

    private val alarms: AlarmManager? = context.getSystemService(AlarmManager::class.java)

    // One each, and kept: an alarm is called off by the listener it was set with.
    private val whileTheAppLives = Countdown.entries.associateWith { countdown ->
        AlarmManager.OnAlarmListener { TimerNotification.show(context, countdown) }
    }

    override fun setFor(countdown: Countdown, endsAtElapsedMillis: Long) {
        val alarms = alarms ?: return
        unschedule(countdown)
        // Leave to schedule can be taken back between the check and the call.
        runCatching {
            if (mayOutliveTheApp(alarms)) {
                alarms.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, endsAtElapsedMillis, broadcast(countdown)
                )
            } else {
                alarms.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    endsAtElapsedMillis,
                    TAG,
                    whileTheAppLives.getValue(countdown),
                    null
                )
            }
        }
    }

    override fun cancel(countdown: Countdown) {
        unschedule(countdown)
        TimerNotification.dismiss(context, countdown)
    }

    private fun unschedule(countdown: Countdown) {
        val alarms = alarms ?: return
        alarms.cancel(broadcast(countdown))
        alarms.cancel(whileTheAppLives.getValue(countdown))
    }

    private fun mayOutliveTheApp(alarms: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    // Told apart by the action as well as the request code: extras alone do
    // not make two pending intents different ones.
    private fun broadcast(countdown: Countdown): PendingIntent = PendingIntent.getBroadcast(
        context,
        countdown.ordinal,
        TimerAlarmReceiver.intentFor(context, countdown),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private companion object {
        const val TAG = "trainr:timer"
    }
}
