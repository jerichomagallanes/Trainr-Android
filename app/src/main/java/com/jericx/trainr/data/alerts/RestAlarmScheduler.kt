package com.jericx.trainr.data.alerts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.jericx.trainr.domain.time.RestAlarm

// The end of a rest, handed to the system to keep: the app's own countdown
// stops when the phone sleeps, and the system's does not.
//
// An alarm that outlives the app needs the person's leave on Android 14 and
// later, and is given by default before that. Without it the alarm is one the
// system drops once the app is out of use, which still covers the case this is
// for: the phone locked on the workout, down beside the bench.
class RestAlarmScheduler(private val context: Context) : RestAlarm {

    private val alarms: AlarmManager? = context.getSystemService(AlarmManager::class.java)
    private val whileTheAppLives = AlarmManager.OnAlarmListener { RestNotification.show(context) }

    override fun setFor(endsAtElapsedMillis: Long) {
        val alarms = alarms ?: return
        unschedule()
        // Leave to schedule can be taken back between the check and the call.
        runCatching {
            if (mayOutliveTheApp(alarms)) {
                alarms.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, endsAtElapsedMillis, broadcast()
                )
            } else {
                alarms.setExact(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP, endsAtElapsedMillis, TAG, whileTheAppLives, null
                )
            }
        }
    }

    override fun cancel() {
        unschedule()
        RestNotification.dismiss(context)
    }

    private fun unschedule() {
        val alarms = alarms ?: return
        alarms.cancel(broadcast())
        alarms.cancel(whileTheAppLives)
    }

    private fun mayOutliveTheApp(alarms: AlarmManager): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()

    private fun broadcast(): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, RestAlarmReceiver::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private companion object {
        const val TAG = "trainr:rest"
        const val REQUEST_CODE = 1
    }
}
