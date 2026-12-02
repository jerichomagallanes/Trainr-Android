package com.jericx.trainr.presentation.workout.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import kotlinx.coroutines.delay

// How long the session has taken, counted afresh every second while it is
// going. Null when there is no session, or none worth showing. Nothing starts
// or stops it: it counts from the first thing done and stands still once the
// day is finished.
@Composable
fun rememberSessionSeconds(
    session: SessionClockUi?,
    now: () -> Long = System::currentTimeMillis
): Int? {
    val seconds by produceState(initialValue = session?.seconds(now()), session) {
        value = session?.seconds(now())
        while (session?.isRunning == true) {
            delay(TICK_MILLIS)
            value = session.seconds(now())
        }
    }
    return seconds
}

private const val TICK_MILLIS = 1000L
