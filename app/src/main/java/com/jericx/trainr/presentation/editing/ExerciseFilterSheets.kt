package com.jericx.trainr.presentation.editing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.jericx.trainr.R
import com.jericx.trainr.domain.catalog.MuscleGroup
import com.jericx.trainr.domain.model.Equipment
import com.jericx.trainr.domain.model.EquipmentChoices
import com.jericx.trainr.domain.model.asDisplayText
import com.jericx.trainr.presentation.common.components.core.EquipmentChoiceChip
import com.jericx.trainr.presentation.common.components.core.TrainrButton
import com.jericx.trainr.presentation.common.components.core.TrainrToggleChip
import com.jericx.trainr.presentation.common.getLocalizedName
import com.jericx.trainr.presentation.common.theme.ComponentHeight
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.trainrColors

// The same pictured chips the setup screen asks about equipment with, so the
// question looks like the one already answered there.
@Composable
fun EquipmentFilterSheet(
    chosen: Set<Equipment>,
    countFor: (Set<Equipment>) -> Int,
    onApply: (Set<Equipment>) -> Unit,
    onDismiss: () -> Unit
) {
    var pending by remember { mutableStateOf(chosen) }

    FilterSheet(
        title = stringResource(R.string.picker_equipment_title),
        count = countFor(pending),
        onClear = { pending = emptySet() },
        onApply = { onApply(pending) },
        onDismiss = onDismiss
    ) {
        EquipmentChoices.chunked(COLUMNS).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                pair.forEach { equipment ->
                    EquipmentChoiceChip(
                        equipment = equipment,
                        label = equipment.getLocalizedName(),
                        selected = equipment in pending,
                        onClick = { pending = pending.toggled(equipment) },
                        modifier = Modifier.weight(1f)
                    )
                }
                if (pair.size < COLUMNS) Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
fun MuscleFilterSheet(
    chosen: Set<MuscleGroup>,
    countFor: (Set<MuscleGroup>) -> Int,
    onApply: (Set<MuscleGroup>) -> Unit,
    onDismiss: () -> Unit
) {
    var pending by remember { mutableStateOf(chosen) }
    val colors = MaterialTheme.trainrColors

    FilterSheet(
        title = stringResource(R.string.picker_muscles_title),
        count = countFor(pending),
        onClear = { pending = emptySet() },
        onApply = { onApply(pending) },
        onDismiss = onDismiss
    ) {
        MuscleSections.forEach { (heading, muscles) ->
            Text(
                text = stringResource(heading),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurfaceMuted,
                modifier = Modifier
                    .padding(top = Spacing.small)
                    .semantics { heading() }
            )
            muscles.chunked(COLUMNS).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                    pair.forEach { muscle ->
                        TrainrToggleChip(
                            text = muscle.asDisplayText(),
                            selected = muscle in pending,
                            onClick = { pending = pending.toggled(muscle) },
                            modifier = Modifier.weight(1f),
                            height = ComponentHeight.Medium,
                            horizontalPadding = Spacing.tight
                        )
                    }
                    if (pair.size < COLUMNS) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

// Choices are held here until the button is pressed, and the button says what
// pressing it will show: a filter that turns out to match nothing is found out
// before the list is emptied, not after.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FilterSheet(
    title: String,
    count: Int,
    onClear: () -> Unit,
    onApply: () -> Unit,
    onDismiss: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val colors = MaterialTheme.trainrColors

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceCard,
        scrimColor = colors.scrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.medium)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp),
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() }
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.tight),
                content = content
            )

            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.tight)) {
                TrainrButton(
                    text = stringResource(R.string.picker_clear),
                    onClick = onClear,
                    isPrimary = false,
                    modifier = Modifier.weight(1f)
                )
                TrainrButton(
                    text = pluralStringResource(R.plurals.picker_show_count, count, count),
                    onClick = onApply,
                    enabled = count > 0,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

private fun <T> Set<T>.toggled(item: T): Set<T> = if (item in this) this - item else this + item

// Grouped the way a body is talked about in a gym, not in the order the enum
// happens to list them.
internal val MuscleSections = listOf(
    R.string.picker_muscles_upper to listOf(
        MuscleGroup.CHEST, MuscleGroup.SHOULDERS, MuscleGroup.BICEPS, MuscleGroup.TRICEPS,
        MuscleGroup.FOREARMS, MuscleGroup.LATS, MuscleGroup.UPPER_BACK, MuscleGroup.TRAPS,
        MuscleGroup.NECK
    ),
    R.string.picker_muscles_core to listOf(MuscleGroup.ABDOMINALS, MuscleGroup.LOWER_BACK),
    R.string.picker_muscles_lower to listOf(
        MuscleGroup.QUADRICEPS, MuscleGroup.HAMSTRINGS, MuscleGroup.GLUTES, MuscleGroup.CALVES,
        MuscleGroup.ABDUCTORS, MuscleGroup.ADDUCTORS
    ),
    R.string.picker_muscles_other to listOf(
        MuscleGroup.CARDIO, MuscleGroup.FULL_BODY, MuscleGroup.OTHER
    )
)

internal const val COLUMNS = 2
