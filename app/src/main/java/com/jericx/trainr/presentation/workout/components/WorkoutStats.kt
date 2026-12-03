package com.jericx.trainr.presentation.workout.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.domain.model.WeightUnit
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.model.RoutineUi
import com.jericx.trainr.presentation.workout.model.SessionClockUi
import com.jericx.trainr.presentation.workout.model.toRoutineUi
import com.jericx.trainr.presentation.workout.sample.SampleWorkoutData
import java.util.Locale
import kotlin.math.roundToInt

// What the session has come to so far, pinned under the bar so it reads the
// same whichever movement is on screen: how long it has taken, how much was
// lifted, and how many sets are done. Nothing starts the clock but the first
// tick, and nothing stops it but finishing.
@Composable
fun WorkoutStats(
    routine: RoutineUi,
    session: SessionClockUi?,
    units: UnitSystem,
    modifier: Modifier = Modifier,
    now: () -> Long = System::currentTimeMillis
) {
    val colors = MaterialTheme.trainrColors
    val seconds = rememberSessionSeconds(session, now)
    val running = session?.isRunning == true && seconds != null
    val duration = SessionClockUi.display(seconds ?: 0)
    val volume = volumeText(routine.volumeKg, units, LocalLocale.current.platformLocale)
    val planned = routine.plannedSetCount
    val ticked = routine.tickedSetCount

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
            horizontalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            Stat(
                label = stringResource(R.string.stat_duration),
                value = duration,
                // Before the first tick there is no session yet, only its zero.
                valueColor = when {
                    running -> colors.brandStrong
                    seconds == null -> colors.onSurfaceMuted
                    else -> colors.onSurface
                },
                tag = STAT_DURATION_TAG,
                modifier = Modifier.weight(1f)
            )
            Stat(
                label = stringResource(R.string.stat_volume),
                value = volume,
                valueColor = colors.onSurface,
                tag = STAT_VOLUME_TAG,
                modifier = Modifier.weight(1f)
            )
            Stat(
                label = stringResource(R.string.stat_sets),
                value = ticked.toString(),
                valueColor = colors.onSurface,
                tag = STAT_SETS_TAG,
                modifier = Modifier.weight(1f)
            )
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(PROGRESS_HEIGHT)
                .background(colors.trackEmpty)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(
                        current = ticked.toFloat(),
                        range = 0f..planned.coerceAtLeast(1).toFloat()
                    )
                }
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(if (planned == 0) 0f else ticked.toFloat() / planned)
                    .height(PROGRESS_HEIGHT)
                    .background(colors.brand)
            )
        }
    }
}

@Composable
private fun Stat(
    label: String,
    value: String,
    valueColor: Color,
    tag: String,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.trainrColors
    Column(
        modifier = modifier
            .testTag(tag)
            // One thing to read, and the clock not read out again every second.
            .clearAndSetSemantics { contentDescription = "$label $value" }
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceMuted
        )
        Text(
            text = value,
            // Figures of one width, so the clock does not shuffle as it counts.
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum"
            ),
            color = valueColor
        )
    }
}

// Whole units in the person's own measure, grouped the way their locale writes
// a large number: 1,440 kg.
@Composable
internal fun volumeText(volumeKg: Float, units: UnitSystem, locale: Locale): String {
    val shown = WeightUnit.forDisplay(volumeKg, units).roundToInt()
    val grouped = String.format(locale, "%,d", shown)
    return stringResource(
        if (units == UnitSystem.IMPERIAL) R.string.volume_lb_format else R.string.volume_kg_format,
        grouped
    )
}

private val PROGRESS_HEIGHT = 3.dp

const val STAT_DURATION_TAG = "stat_duration"
const val STAT_VOLUME_TAG = "stat_volume"
const val STAT_SETS_TAG = "stat_sets"

@Preview(showBackground = true)
@Composable
private fun WorkoutStatsPreview() {
    TrainrTheme {
        WorkoutStats(
            routine = SampleWorkoutData.dayFor(SampleWorkoutData.DEFAULT_DAY_NUMBER)
                .toRoutineUi(catalog = SampleWorkoutData.catalog),
            session = SessionClockUi(startedAtMillis = 0),
            units = UnitSystem.METRIC,
            now = { 754_000 }
        )
    }
}
