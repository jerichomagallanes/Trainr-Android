package com.jericx.trainr.presentation.editing

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import com.jericx.trainr.presentation.common.components.core.TrainrQuietButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jericx.trainr.R
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.editing.ExerciseRecords
import com.jericx.trainr.domain.model.ExerciseMeasure
import com.jericx.trainr.domain.model.PerformedSet
import com.jericx.trainr.domain.model.UnitSystem
import com.jericx.trainr.domain.model.asDisplayText
import com.jericx.trainr.presentation.common.cautionText
import com.jericx.trainr.presentation.common.components.core.TrainrButton
import com.jericx.trainr.presentation.common.components.core.TrainrToggleChip
import com.jericx.trainr.presentation.common.components.layout.TrainrScaffold
import com.jericx.trainr.presentation.common.components.layout.TrainrTopBar
import com.jericx.trainr.presentation.common.components.typography.TrainrScreenTitle
import com.jericx.trainr.presentation.common.theme.ComponentHeight
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.components.VideoTutorial
import com.jericx.trainr.presentation.workout.components.formatSeconds
import com.jericx.trainr.presentation.workout.components.formatWeight
import com.jericx.trainr.presentation.workout.model.YouTubeVideo
import com.jericx.trainr.presentation.workout.util.WorkoutDateFormatter
import java.util.Locale

@Composable
fun ExerciseDetailScreen(
    state: ExerciseDetailUiState,
    // What the button at the bottom does, or null when the page was opened
    // only to read: on a movement already in the workout there is nothing to add.
    offer: ExerciseOffer? = null,
    onAccept: () -> Unit = {},
    onEdit: () -> Unit = {},
    onDelete: () -> Unit = {},
    onBack: () -> Unit = {},
    // Opened from a workout, the page is there to read: changing or deleting
    // one of their own movements belongs to the editor.
    allowsChanges: Boolean = true
) {
    var askToDelete by rememberSaveable { mutableStateOf(false) }
    var showHistory by rememberSaveable { mutableStateOf(false) }
    var showVideo by rememberSaveable { mutableStateOf(false) }
    val colors = MaterialTheme.trainrColors

    val content: @Composable (Modifier) -> Unit = { modifier ->
        if (state.hasLoaded) {
            Column(
                modifier = modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = Spacing.screen, vertical = Spacing.medium),
                verticalArrangement = Arrangement.spacedBy(Spacing.medium)
            ) {
                TrainrScreenTitle(
                    text = state.name.uppercase(LocalLocale.current.platformLocale),
                    modifier = Modifier.semantics { heading() }
                )
                AboutTheMovement(state)

                // One of their own has no how-to to switch to, so there is no
                // switch: what they have done with it is the page.
                if (state.isOwn) {
                    Text(
                        text = stringResource(R.string.own_no_how_to),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceMuted
                    )
                    History(state)
                    // Still on their list, it is still theirs to change or to
                    // take off it. A deleted one is only its history.
                    if (state.canChange && allowsChanges) {
                        TrainrButton(
                            text = stringResource(R.string.own_edit),
                            onClick = onEdit,
                            isPrimary = false
                        )
                        TrainrQuietButton(
                            text = stringResource(R.string.own_delete),
                            onClick = { askToDelete = true }
                        )
                    }
                    return@Column
                }

                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                    TrainrToggleChip(
                        text = stringResource(R.string.exercise_tab_how_to),
                        selected = !showHistory,
                        onClick = { showHistory = false },
                        modifier = Modifier.weight(1f),
                        height = ComponentHeight.Field
                    )
                    TrainrToggleChip(
                        text = stringResource(R.string.exercise_tab_history),
                        selected = showHistory,
                        onClick = { showHistory = true },
                        modifier = Modifier.weight(1f),
                        height = ComponentHeight.Field
                    )
                }

                if (showHistory) {
                    History(state)
                } else {
                    HowTo(state, showVideo) { showVideo = !showVideo }
                }
            }
        }
    }

    if (askToDelete) {
        AlertDialog(
            onDismissRequest = { askToDelete = false },
            title = { Text(text = stringResource(R.string.own_delete_title, state.name)) },
            text = { Text(text = stringResource(R.string.own_delete_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        askToDelete = false
                        onDelete()
                    }
                ) {
                    Text(text = stringResource(R.string.own_delete), color = colors.dangerInk)
                }
            },
            dismissButton = {
                TextButton(onClick = { askToDelete = false }) {
                    Text(text = stringResource(R.string.cancel), color = colors.onSurface)
                }
            }
        )
    }

    if (offer == null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.surfacePage)
        ) {
            TrainrTopBar(onBackClick = onBack)
            content(Modifier.weight(1f))
        }
    } else {
        TrainrScaffold(
            onBackClick = onBack,
            bottomButton = {
                TrainrButton(
                    text = stringResource(
                        when (offer) {
                            ExerciseOffer.ADD -> R.string.exercise_add_to_workout
                            ExerciseOffer.REPLACE -> R.string.exercise_use_instead
                        }
                    ),
                    onClick = onAccept
                )
            }
        ) { padding -> content(Modifier.padding(padding)) }
    }
}

enum class ExerciseOffer { ADD, REPLACE }

@Composable
private fun AboutTheMovement(state: ExerciseDetailUiState) {
    val colors = MaterialTheme.trainrColors
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall)) {
        state.primary?.let { primary ->
            Text(
                text = buildAnnotatedString {
                    append(stringResource(R.string.muscle_primary_label) + ": ")
                    withStyle(SpanStyle(color = colors.onSurface, fontWeight = FontWeight.Medium)) {
                        append(primary.asDisplayText())
                    }
                    if (state.secondary.isNotEmpty()) {
                        append(SEPARATOR)
                        append(stringResource(R.string.muscle_secondary_label) + ": ")
                        append(state.secondary.joinToString(", ") { it.asDisplayText() })
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceMuted
            )
        }
        if (state.summary.isNotBlank()) {
            Text(
                text = state.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface
            )
        }
        if (state.cautions.isNotEmpty()) {
            Text(
                text = stringResource(R.string.caution_title),
                style = MaterialTheme.typography.labelMedium,
                color = colors.dangerInk
            )
            state.cautions.forEach { injury ->
                Text(
                    text = injury.cautionText(),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.dangerInk
                )
            }
        }
    }
}

@Composable
private fun HowTo(state: ExerciseDetailUiState, showVideo: Boolean, onToggleVideo: () -> Unit) {
    val colors = MaterialTheme.trainrColors

    if (state.steps.isEmpty() && state.videoUrl == null) {
        Text(
            text = stringResource(R.string.exercise_no_how_to),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceMuted
        )
        return
    }

    // Numbered here rather than in the data, as on the session screen: the
    // catalog stores the step, not its position.
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.tight)) {
        state.steps.forEachIndexed { index, step ->
            Row {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.width(STEP_NUMBER)
                )
                Text(
                    text = step,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface
                )
            }
        }
    }

    // Behind a tap, as everywhere: the tutorial is the one thing on this page
    // that reaches for the network, and nothing does that unasked.
    YouTubeVideo.from(state.videoUrl)?.let { video ->
        VideoTutorial(video = video, isExpanded = showVideo, onToggle = onToggleVideo)
    }
}

@Composable
private fun History(state: ExerciseDetailUiState) {
    val colors = MaterialTheme.trainrColors
    val locale = LocalLocale.current.platformLocale

    if (state.sessions.isEmpty()) {
        Text(
            text = stringResource(R.string.exercise_no_history),
            style = MaterialTheme.typography.bodyLarge,
            color = colors.onSurfaceMuted
        )
        return
    }

    Records(state.records, state.measure, state.units)

    // One session is a point, not a trend, and a chart of one would draw a
    // dot and call it progress.
    if (state.chart.size > 1) ProgressChart(state, locale)

    Text(
        text = stringResource(R.string.exercise_sessions),
        style = MaterialTheme.typography.titleMedium,
        color = colors.onSurface,
        modifier = Modifier.semantics { heading() }
    )
    state.sessions.forEach { session ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.medium)
                .border(1.dp, colors.outlineControl, MaterialTheme.shapes.medium)
                .padding(Spacing.card),
            verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall)
        ) {
            Text(
                text = session.title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface
            )
            Text(
                text = WorkoutDateFormatter.formatFullDate(session.dateMillis, locale),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceMuted
            )
            session.sets.forEach { set ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = set.setNumber.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceMuted,
                        modifier = Modifier.width(SET_NUMBER)
                    )
                    Text(
                        text = set.written(state.units),
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun Records(records: ExerciseRecords, measure: ExerciseMeasure, units: UnitSystem) {
    val rows = buildList {
        records.heaviest?.let { add(R.string.record_heaviest to it.written(units)) }
        records.estimatedOneRepMaxKg?.let {
            add(R.string.record_one_rep_max to weightText(it, units))
        }
        records.biggest?.let { add(R.string.record_best_set to it.written(units)) }
        // Reps are the record only where there is no load to be one.
        if (measure == ExerciseMeasure.REPS) {
            records.mostReps?.let {
                add(R.string.record_most_reps to pluralStringResource(R.plurals.reps_count, it, it))
            }
        }
        if (measure == ExerciseMeasure.DURATION) {
            records.longestSeconds?.let { add(R.string.record_longest to formatSeconds(it)) }
        }
    }
    if (rows.isEmpty()) return

    val colors = MaterialTheme.trainrColors
    Column {
        Text(
            text = stringResource(R.string.exercise_records),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        rows.forEach { (label, value) ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.tight),
                horizontalArrangement = Arrangement.spacedBy(Spacing.tight)
            ) {
                Text(
                    text = stringResource(label),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface
                )
            }
            HorizontalDivider(color = colors.surfaceSunken)
        }
    }
}

// The best of each session, oldest on the left. Drawn rather than brought in:
// one line and its dots is not worth a charting library in the bundle.
@Composable
private fun ProgressChart(state: ExerciseDetailUiState, locale: Locale) {
    val colors = MaterialTheme.trainrColors
    val points = state.chart
    val low = points.minOf { it.value }
    val high = points.maxOf { it.value }
    val first = points.first()
    val last = points.last()
    val described = stringResource(
        R.string.exercise_chart_description,
        points.size,
        state.chartValue(first.value),
        state.chartValue(last.value)
    )

    Column(verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall)) {
        Text(
            text = stringResource(
                when (state.measure) {
                    ExerciseMeasure.WEIGHT_AND_REPS -> R.string.exercise_chart_weight
                    ExerciseMeasure.REPS -> R.string.exercise_chart_reps
                    ExerciseMeasure.DURATION -> R.string.exercise_chart_time
                }
            ),
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
            modifier = Modifier.semantics { heading() }
        )
        Text(
            text = state.chartValue(high),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceMuted
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(CHART_HEIGHT)
                .semantics { contentDescription = described }
        ) {
            val inset = DOT_RADIUS.toPx()
            val width = size.width - inset * 2
            val height = size.height - inset * 2
            // A flat line sits in the middle rather than on the floor, where
            // it would read as zero.
            val span = (high - low).takeIf { it > 0f }
            fun at(index: Int): Offset {
                val x = inset + width * index / (points.size - 1)
                val share = span?.let { (points[index].value - low) / it } ?: 0.5f
                return Offset(x, inset + height * (1f - share))
            }
            drawLine(colors.surfaceSunken, Offset(0f, inset), Offset(size.width, inset), 1.dp.toPx())
            drawLine(
                colors.surfaceSunken,
                Offset(0f, size.height - inset),
                Offset(size.width, size.height - inset),
                1.dp.toPx()
            )
            val line = Path().apply {
                points.indices.forEach { index ->
                    val point = at(index)
                    if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                }
            }
            drawPath(
                path = line,
                color = colors.brandLarge,
                style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
            points.indices.forEach { drawCircle(colors.brandLarge, inset, at(it)) }
        }
        Text(
            text = state.chartValue(low),
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceMuted
        )
        Row {
            Text(
                text = WorkoutDateFormatter.formatMediumUtcDate(first.dateMillis, locale),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceMuted,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = WorkoutDateFormatter.formatMediumUtcDate(last.dateMillis, locale),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceMuted
            )
        }
    }
}

@Composable
private fun ExerciseDetailUiState.chartValue(value: Float): String = when (measure) {
    ExerciseMeasure.WEIGHT_AND_REPS -> weightText(value, units)
    ExerciseMeasure.REPS -> pluralStringResource(R.plurals.reps_count, value.toInt(), value.toInt())
    ExerciseMeasure.DURATION -> formatSeconds(value.toInt())
}

@Composable
private fun weightText(kg: Float, units: UnitSystem): String = stringResource(
    R.string.weight_with_unit_format,
    formatWeight(kg, units),
    stringResource(
        if (units == UnitSystem.IMPERIAL) R.string.weight_column_lbs else R.string.weight_column
    )
)

// A set as it would be said aloud: the load and the reps, the reps alone, or
// how long it was held.
@Composable
private fun PerformedSet.written(units: UnitSystem): String {
    val load = weightKg?.takeIf { it > 0f }
    val count = reps
    val held = seconds
    return when {
        load != null && count != null ->
            stringResource(R.string.set_load_times_reps_format, weightText(load, units), count)
        count != null -> pluralStringResource(R.plurals.reps_count, count, count)
        held != null -> formatSeconds(held)
        else -> ""
    }
}

private const val SEPARATOR = "  ·  "
private val STEP_NUMBER = 28.dp
private val SET_NUMBER = 28.dp
private val CHART_HEIGHT = 140.dp
private val DOT_RADIUS = 4.dp

@Preview(showBackground = true, heightDp = 900)
@Composable
private fun ExerciseDetailScreenPreview() {
    TrainrTheme {
        ExerciseDetailScreen(
            state = ExerciseDetailUiState(
                hasLoaded = true,
                name = "Bench Press (Barbell)",
                measure = ExerciseMeasure.WEIGHT_AND_REPS,
                primary = MuscleGroup.CHEST,
                secondary = listOf(MuscleGroup.SHOULDERS, MuscleGroup.TRICEPS),
                summary = "The barbell press. Keep your shoulder blades pinned.",
                steps = listOf("Lie on the bench.", "Lower the bar to your chest.", "Press it back up.")
            ),
            offer = ExerciseOffer.ADD
        )
    }
}
