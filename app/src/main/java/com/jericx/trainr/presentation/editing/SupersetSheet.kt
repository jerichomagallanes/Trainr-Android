package com.jericx.trainr.presentation.editing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.sp
import com.jericx.trainr.R
import com.jericx.trainr.domain.editing.DraftExercise
import com.jericx.trainr.domain.editing.Supersets
import com.jericx.trainr.presentation.common.components.core.TrainrOptionRow
import com.jericx.trainr.presentation.common.components.core.TrainrQuietButton
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.trainrColors

// Every other movement in the workout, to be done back to back with the one
// the sheet was opened on. One that is already in a superset says which, since
// choosing it joins that superset rather than starting another.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SupersetSheet(
    of: DraftExercise,
    exercises: List<DraftExercise>,
    onPick: (withDraftKey: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.trainrColors
    val letters = Supersets.lettersOf(exercises.map { it.exercise })

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceCard,
        scrimColor = colors.scrim
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            Text(
                text = stringResource(R.string.superset_sheet_title),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp),
                color = colors.onSurface,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                text = stringResource(R.string.superset_sheet_hint, of.exercise.name),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted
            )
            exercises.forEachIndexed { index, other ->
                if (other.key != of.key) {
                    TrainrOptionRow(
                        title = other.exercise.name,
                        description = letters[index]?.let {
                            stringResource(R.string.superset_label, Supersets.letter(it))
                        },
                        onClick = { onPick(other.key) }
                    )
                }
            }
            TrainrQuietButton(text = stringResource(R.string.cancel), onClick = onDismiss)
        }
    }
}
