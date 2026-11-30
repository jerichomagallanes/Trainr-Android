package com.jericx.trainr.presentation.workout.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.domain.editing.Supersets
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.trainrColors

// The same words on every movement of a superset, so the pair is read as a
// pair wherever its cards happen to sit. The letter tells two supersets apart
// without asking colour to do it.
@Composable
fun SupersetTag(letter: Int, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.trainrColors
    Text(
        text = stringResource(R.string.superset_label, Supersets.letter(letter)).uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = colors.onSurfaceEmphasis,
        modifier = modifier
            .background(colors.surfaceEmphasis, MaterialTheme.shapes.small)
            .padding(horizontal = Spacing.small, vertical = 2.dp)
    )
}
