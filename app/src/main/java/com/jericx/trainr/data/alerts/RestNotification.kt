package com.jericx.trainr.data.alerts

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import com.jericx.trainr.R

// The one thing the app ever puts on the lock screen: that the rest is over.
object RestNotification {

    // With the app in front, the screen says it and plays its own tone. One
    // alarm for one rest, not two.
    //
    // Posting without leave is not an error, only a notification nobody sees,
    // so there is nothing to check first that the system does not check itself.
    @SuppressLint("MissingPermission")
    fun show(context: Context) {
        if (isInFront()) return
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        notifications.createNotificationChannel(channel(context))
        notifications.notify(ID, notification(context))
    }

    fun dismiss(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID)
    }

    private fun isInFront(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun channel(context: Context) =
        NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(context.getString(R.string.rest_channel_name))
            .setDescription(context.getString(R.string.rest_channel_description))
            .build()

    private fun notification(context: Context) =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rest)
            .setContentTitle(context.getString(R.string.rest_over_title))
            .setContentText(context.getString(R.string.rest_over_body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            // Before channels, these two are what a channel now decides.
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            // Nothing in it is private: it names no movement and no number.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            // A rest that ended ten minutes ago is not news.
            .setTimeoutAfter(STALE_AFTER_MILLIS)
            .setContentIntent(backToTheApp(context))
            .build()

    // The same intent the launcher sends, so the workout comes back as it was
    // left rather than being opened afresh.
    private fun backToTheApp(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(
            context, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    const val ID = 2101
    private const val CHANNEL = "rest"
    private const val STALE_AFTER_MILLIS = 10 * 60 * 1000L
}
