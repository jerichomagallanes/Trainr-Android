package com.jericx.trainr.data.alerts

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.jericx.trainr.R
import com.jericx.trainr.domain.time.Countdown
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

// The end of a countdown, kept by the system and said on the lock screen. No
// screen of the app is in front here, which is the case the notification is for.
@RunWith(AndroidJUnit4::class)
class TimerAlarmSchedulerTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val alarm = TimerAlarmScheduler(context)

    @Before
    fun setUp() = callEverythingOff()

    @After
    fun tearDown() = callEverythingOff()

    private fun callEverythingOff() = Countdown.entries.forEach { alarm.cancel(it) }

    private fun said(countdown: Countdown): Notification? =
        notifications.activeNotifications
            .firstOrNull { it.id == TimerNotification.idOf(countdown) }?.notification

    private fun isSaid(countdown: Countdown = Countdown.REST): Boolean = said(countdown) != null

    private fun waitUntilSaid(withinMillis: Long, countdown: Countdown = Countdown.REST): Boolean =
        waitUntil(withinMillis) { isSaid(countdown) }

    private fun waitUntil(withinMillis: Long, condition: () -> Boolean): Boolean {
        val deadline = SystemClock.elapsedRealtime() + withinMillis
        while (SystemClock.elapsedRealtime() < deadline) {
            if (condition()) return true
            Thread.sleep(POLL_MILLIS)
        }
        return condition()
    }

    private fun soon(millis: Long = COUNTDOWN_MILLIS) = SystemClock.elapsedRealtime() + millis

    @Test
    fun theEndOfARestIsSaidWhenItsMomentComesAndNotBefore() {
        alarm.setFor(Countdown.REST, soon())

        assertThat(isSaid()).isFalse()
        assertThat(waitUntilSaid(COUNTDOWN_MILLIS + PATIENCE_MILLIS)).isTrue()
        assertThat(said(Countdown.REST)?.extras?.getString(Notification.EXTRA_TITLE))
            .isEqualTo(context.getString(R.string.rest_over_title))
    }

    @Test
    fun aRestCalledOffSaysNothing() {
        alarm.setFor(Countdown.REST, soon())
        alarm.cancel(Countdown.REST)

        assertThat(waitUntilSaid(COUNTDOWN_MILLIS + PATIENCE_MILLIS)).isFalse()
    }

    // More time moves the one alarm; it does not leave the earlier one to ring.
    @Test
    fun aRestGivenMoreTimeIsSaidAtItsNewEndOnly() {
        alarm.setFor(Countdown.REST, soon())
        alarm.setFor(Countdown.REST, soon(LONGER_COUNTDOWN_MILLIS))

        assertThat(waitUntilSaid(COUNTDOWN_MILLIS + PATIENCE_MILLIS / 2)).isFalse()
        assertThat(waitUntilSaid(LONGER_COUNTDOWN_MILLIS)).isTrue()
    }

    // A set that is itself a span of time ends in its own words.
    @Test
    fun theEndOfAHoldIsSaidInItsOwnWords() {
        alarm.setFor(Countdown.HOLD, soon())

        assertThat(waitUntilSaid(COUNTDOWN_MILLIS + PATIENCE_MILLIS, Countdown.HOLD)).isTrue()
        assertThat(said(Countdown.HOLD)?.extras?.getString(Notification.EXTRA_TITLE))
            .isEqualTo(context.getString(R.string.hold_over_title))
        assertThat(isSaid(Countdown.REST)).isFalse()
    }

    // A rest can be running while a hold is, so neither may answer for the other.
    @Test
    fun aRestAndAHoldAreKeptApart() {
        alarm.setFor(Countdown.REST, soon())
        alarm.setFor(Countdown.HOLD, soon())
        alarm.cancel(Countdown.REST)

        assertThat(waitUntilSaid(COUNTDOWN_MILLIS + PATIENCE_MILLIS, Countdown.HOLD)).isTrue()
        assertThat(isSaid(Countdown.REST)).isFalse()
    }

    // Up to Android 13 the system keeps the alarm itself, and it does from 14
    // once the person allows it. That alarm comes back through the receiver,
    // a different way in from the one the tests above take on a new phone.
    // Leave to schedule it cannot be given and taken back inside a test, since
    // taking it back ends the app's process, so the receiver is rung directly.
    @Test
    fun anAlarmTheSystemKeptForTheAppIsSaidThroughTheReceiver() {
        context.sendBroadcast(TimerAlarmReceiver.intentFor(context, Countdown.HOLD))

        assertThat(waitUntilSaid(PATIENCE_MILLIS, Countdown.HOLD)).isTrue()
        assertThat(isSaid(Countdown.REST)).isFalse()
    }

    @Test
    fun callingARestOffTakesDownWhatWasAlreadySaid() {
        TimerNotification.show(context, Countdown.REST)
        assertThat(waitUntilSaid(PATIENCE_MILLIS)).isTrue()

        alarm.cancel(Countdown.REST)

        assertThat(waitUntil(PATIENCE_MILLIS) { !isSaid() }).isTrue()
    }

    private companion object {
        const val COUNTDOWN_MILLIS = 2_000L
        const val LONGER_COUNTDOWN_MILLIS = 7_000L
        const val PATIENCE_MILLIS = 4_000L
        const val POLL_MILLIS = 100L
    }
}
