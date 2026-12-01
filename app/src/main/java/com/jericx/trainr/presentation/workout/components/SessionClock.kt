package com.jericx.trainr.presentation.workout.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import kotlinx.coroutines.delay

// How long the session has been going, in the bar at the top so it is in the
// same place whichever movement is on screen. Nothing starts or stops it: it
// counts from the first thing done and stands still once the day is finished.
// The dot is there only while it is counting.
@Composable
fun SessionClock(
    session: SessionClockUi,
    modifier: Modifier = Modifier,
    now: () -> Long = System::currentTimeMillis
) {
    val shown = rememberSessionSeconds(session, now) ?: return

    val colors = MaterialTheme.trainrColors
    val time = SessionClockUi.display(shown)
    val description = stringResource(
        if (session.isRunning) R.string.session_time_description else R.string.session_took_description,
        time
    )

    Row(
        modifier = modifier
            .padding(end = Spacing.screen)
            // One thing to read, and not read out again every second.
            .clearAndSetSemantics { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.extraSmall)
    ) {
        if (session.isRunning) {
            Box(
                modifier = Modifier
                    .size(DOT_SIZE)
                    .background(colors.brand, CircleShape)
            )
        }
        Text(
            text = time,
            // Figures of one width, so the time does not shuffle as it counts.
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
            color = if (session.isRunning) colors.onSurface else colors.onSurfaceMuted
        )
    }
}

// How long the session has taken, counted afresh every second while it is
// going. Null when there is no session, or none worth showing.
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
private val DOT_SIZE = 8.dp

@Preview(showBackground = true)
@Composable
private fun SessionClockPreview() {
    TrainrTheme {
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.medium)) {
            SessionClock(SessionClockUi(startedAtMillis = 0), now = { 754_000 })
            SessionClock(SessionClockUi(startedAtMillis = 0, endedAtMillis = 2_467_000))
        }
    }
}
