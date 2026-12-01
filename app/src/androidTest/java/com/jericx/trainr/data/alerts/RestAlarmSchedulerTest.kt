package com.jericx.trainr.data.alerts

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// The end of a rest, kept by the system and said on the lock screen. No screen
// of the app is in front here, which is the case the notification is for.
@RunWith(AndroidJUnit4::class)
class RestAlarmSchedulerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val alarm = RestAlarmScheduler(context)

    @Before
    fun setUp() = alarm.cancel()

    @After
    fun tearDown() = alarm.cancel()

    private fun isSaid(): Boolean =
        notifications.activeNotifications.any { it.id == RestNotification.ID }

    private fun waitUntilSaid(withinMillis: Long): Boolean = waitUntil(withinMillis) { isSaid() }

    private fun waitUntil(withinMillis: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + withinMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return true
            Thread.sleep(POLL_MILLIS)
        }
        return condition()
    }

    @Test
    fun theEndOfARestIsSaidWhenItsMomentComesAndNotBefore() {
        alarm.setFor(SystemClock.elapsedRealtime() + REST_MILLIS)

        assertThat(isSaid()).isFalse()
        assertThat(waitUntilSaid(REST_MILLIS + PATIENCE_MILLIS)).isTrue()
    }

    @Test
    fun aRestCalledOffSaysNothing() {
        alarm.setFor(SystemClock.elapsedRealtime() + REST_MILLIS)
        alarm.cancel()

        assertThat(waitUntilSaid(REST_MILLIS + PATIENCE_MILLIS)).isFalse()
    }

    // More time moves the one alarm; it does not leave the earlier one to ring.
    @Test
    fun aRestGivenMoreTimeIsSaidAtItsNewEndOnly() {
        alarm.setFor(SystemClock.elapsedRealtime() + REST_MILLIS)
        alarm.setFor(SystemClock.elapsedRealtime() + LONGER_REST_MILLIS)

        assertThat(waitUntilSaid(REST_MILLIS + PATIENCE_MILLIS / 2)).isFalse()
        assertThat(waitUntilSaid(LONGER_REST_MILLIS)).isTrue()
    }

    // Up to Android 13 the system keeps the alarm itself, and it does from 14
    // once the person allows it. That alarm comes back through the receiver,
    // a different way in from the one the tests above take on a new phone.
    // Leave to schedule it cannot be given and taken back inside a test, since
    // taking it back ends the app's process, so the receiver is rung directly.
    @Test
    fun anAlarmTheSystemKeptForTheAppIsSaidThroughTheReceiver() {
        context.sendBroadcast(Intent(context, RestAlarmReceiver::class.java))

        assertThat(waitUntilSaid(PATIENCE_MILLIS)).isTrue()
    }

    @Test
    fun callingARestOffTakesDownWhatWasAlreadySaid() {
        RestNotification.show(context)
        assertThat(waitUntilSaid(PATIENCE_MILLIS)).isTrue()

        alarm.cancel()

        val deadline = SystemClock.elapsedRealtime() + PATIENCE_MILLIS
        while (isSaid() && SystemClock.elapsedRealtime() < deadline) Thread.sleep(POLL_MILLIS)
        assertThat(isSaid()).isFalse()
    }

    private companion object {
        const val REST_MILLIS = 2_000L
        const val LONGER_REST_MILLIS = 7_000L
        const val PATIENCE_MILLIS = 4_000L
        const val POLL_MILLIS = 100L
    }
}
