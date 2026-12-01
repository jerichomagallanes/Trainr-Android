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
import com.jericx.trainr.domain.time.Countdown

// The only things the app ever puts on the lock screen: that a rest is over,
// and that a timed set is.
object TimerNotification {

    // With the app in front, the screen says it and plays its own tone. One
    // alarm for one countdown, not two.
    //
    // Posting without leave is not an error, only a notification nobody sees,
    // so there is nothing to check first that the system does not check itself.
    @SuppressLint("MissingPermission")
    fun show(context: Context, countdown: Countdown) {
        if (isInFront()) return
        val notifications = NotificationManagerCompat.from(context)
        if (!notifications.areNotificationsEnabled()) return
        notifications.createNotificationChannel(channel(context))
        notifications.notify(idOf(countdown), notification(context, countdown))
    }

    fun dismiss(context: Context, countdown: Countdown) {
        NotificationManagerCompat.from(context).cancel(idOf(countdown))
    }

    // Whatever was said has been seen once the app is in front again.
    fun dismissAll(context: Context) {
        Countdown.entries.forEach { dismiss(context, it) }
    }

    fun idOf(countdown: Countdown): Int = FIRST_ID + countdown.ordinal

    private fun isInFront(): Boolean =
        ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)

    private fun channel(context: Context) =
        NotificationChannelCompat.Builder(CHANNEL, NotificationManagerCompat.IMPORTANCE_HIGH)
            .setName(context.getString(R.string.timers_channel_name))
            .setDescription(context.getString(R.string.timers_channel_description))
            .build()

    private fun notification(context: Context, countdown: Countdown) =
        NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_rest)
            .setContentTitle(context.getString(titleOf(countdown)))
            .setContentText(context.getString(bodyOf(countdown)))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            // Before channels, these two are what a channel now decides.
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            // Nothing in it is private: it names no movement and no number.
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            // A countdown that ended ten minutes ago is not news.
            .setTimeoutAfter(STALE_AFTER_MILLIS)
            .setContentIntent(backToTheApp(context))
            .build()

    private fun titleOf(countdown: Countdown) = when (countdown) {
        Countdown.REST -> R.string.rest_over_title
        Countdown.HOLD -> R.string.hold_over_title
    }

    private fun bodyOf(countdown: Countdown) = when (countdown) {
        Countdown.REST -> R.string.rest_over_body
        Countdown.HOLD -> R.string.hold_over_body
    }

    // The same intent the launcher sends, so the workout comes back as it was
    // left rather than being opened afresh.
    private fun backToTheApp(context: Context): PendingIntent? {
        val launch = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(
            context, 0, launch, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private const val FIRST_ID = 2101
    private const val CHANNEL = "timers"
    private const val STALE_AFTER_MILLIS = 10 * 60 * 1000L
}
