package com.jericx.trainr.data.alerts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

// Where the system hands the end of a rest back when it kept the alarm itself,
// which it may do after the app's process is gone.
class RestAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        RestNotification.show(context.applicationContext)
    }
}
