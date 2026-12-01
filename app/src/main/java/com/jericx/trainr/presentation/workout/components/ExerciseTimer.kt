package com.jericx.trainr.presentation.workout.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.components.core.TrainrPillButton
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.model.ExerciseTimerUi

@Composable
fun ExerciseTimer(
    timer: ExerciseTimerUi?,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReset: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (timer == null) {
        TrainrPillButton(
            text = stringResource(R.string.start_timer),
            iconRes = R.drawable.ic_play_arrow,
            onClick = onStart,
            modifier = modifier
        )
        return
    }

    val colors = MaterialTheme.trainrColors

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.card)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .border(2.dp, colors.brand, MaterialTheme.shapes.medium)
                .padding(vertical = Spacing.card),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            // Counted up, the figure is what has been held, not what is left.
            val remaining = stringResource(
                if (timer.countsUp) R.string.timer_elapsed else R.string.timer_remaining,
                timer.display
            )
            Text(
                text = timer.display,
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.SemiBold
                ),
                color = colors.brandStrong,
                modifier = Modifier.semantics { contentDescription = remaining }
            )
            Text(
                text = stringResource(
                    when {
                        timer.isFinished -> R.string.timer_finished
                        timer.isRunning -> R.string.exercise_in_progress
                        else -> R.string.timer_paused
                    }
                ),
                style = MaterialTheme.typography.bodySmall,
                color = if (timer.isFinished) colors.brandStrong else colors.onSurfaceMuted,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
            if (!timer.isFinished) {
                if (timer.isRunning) {
                    TrainrPillButton(
                        text = stringResource(R.string.pause_timer),
                        iconRes = R.drawable.ic_pause,
                        onClick = onPause
                    )
                } else {
                    TrainrPillButton(
                        text = stringResource(R.string.resume_timer),
                        iconRes = R.drawable.ic_play_arrow,
                        onClick = onResume
                    )
                }
            }

            TrainrPillButton(
                text = stringResource(R.string.reset_timer),
                iconRes = R.drawable.ic_restart,
                onClick = onReset,
                filled = false
            )

            TrainrPillButton(
                text = stringResource(R.string.stop_timer),
                iconRes = R.drawable.ic_stop,
                onClick = onStop,
                filled = false
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ExerciseTimerPreview() {
    TrainrTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.screen),
            modifier = Modifier.padding(Spacing.screen)
        ) {
            ExerciseTimer(
                timer = null,
                onStart = {},
                onPause = {},
                onResume = {},
                onReset = {},
                onStop = {}
            )
            ExerciseTimer(
                timer = ExerciseTimerUi(position = 2, remainingSeconds = 58, isRunning = true),
                onStart = {},
                onPause = {},
                onResume = {},
                onReset = {},
                onStop = {}
            )
            ExerciseTimer(
                timer = ExerciseTimerUi(position = 4, remainingSeconds = 58, isRunning = false),
                onStart = {},
                onPause = {},
                onResume = {},
                onReset = {},
                onStop = {}
            )
            ExerciseTimer(
                timer = ExerciseTimerUi(
                    position = 6,
                    remainingSeconds = 0,
                    isRunning = false,
                    totalSeconds = 300,
                    isFinished = true
                ),
                onStart = {},
                onPause = {},
                onResume = {},
                onReset = {},
                onStop = {}
            )
        }
    }
}
