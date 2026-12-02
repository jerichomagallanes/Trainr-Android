package com.jericx.trainr.presentation.workout.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.model.RestTimerUi

// The rest between two sets, pinned under the workout so it is in the same
// place whichever movement is on screen. It starts itself when a set is
// ticked and leaves when it runs out, so the only things to press are the
// three that change it: less time, more time, or none.
@Composable
fun RestBar(
    rest: RestTimerUi,
    onAddTime: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
    onSubtractTime: () -> Unit = {}
) {
    val colors = MaterialTheme.trainrColors
    val remaining = stringResource(R.string.rest_remaining, rest.display)

    // On the card surface, so the filled -15/+15 stand out from it in both
    // themes: in dark, the raised surface is their own fill.
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceCard)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(colors.trackEmpty)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(rest.fractionLeft)
                    .height(3.dp)
                    .background(colors.brand)
            )
        }

        Text(
            text = rest.face,
            style = MaterialTheme.typography.displayMedium.copy(
                fontSize = FACE_SIZE,
                lineHeight = FACE_SIZE,
                fontWeight = FontWeight.SemiBold,
                // Figures of one width, so the face does not shuffle as it counts.
                fontFeatureSettings = "tnum"
            ),
            color = colors.onSurface,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.medium, bottom = Spacing.small)
                // Said as how long is left, and not announced every second:
                // the end of the rest is what is announced.
                .semantics { contentDescription = remaining }
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = Spacing.screen, end = Spacing.screen, bottom = Spacing.medium),
            horizontalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            RestAction(
                text = stringResource(R.string.rest_subtract_time),
                description = stringResource(R.string.rest_subtract_time_description),
                fill = colors.surfaceControl,
                ink = colors.onSurface,
                onClick = onSubtractTime,
                modifier = Modifier.weight(1f)
            )
            RestAction(
                text = stringResource(R.string.rest_add_time),
                description = stringResource(R.string.rest_add_time_description),
                fill = colors.surfaceControl,
                ink = colors.onSurface,
                onClick = onAddTime,
                modifier = Modifier.weight(1f)
            )
            RestAction(
                text = stringResource(R.string.rest_skip),
                description = stringResource(R.string.rest_skip_description),
                // Brand under a label counts as large text, as on the primary button.
                fill = colors.brandLarge,
                ink = colors.onBrand,
                onClick = onSkip,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun RestAction(
    text: String,
    description: String,
    fill: Color,
    ink: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .heightIn(min = ACTION_HEIGHT)
            .clip(MaterialTheme.shapes.medium)
            .background(fill)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = ink
        )
    }
}

private val ACTION_HEIGHT = 48.dp
private val FACE_SIZE = 56.sp

@Preview(showBackground = true)
@Composable
private fun RestBarPreview() {
    TrainrTheme {
        RestBar(
            rest = RestTimerUi(
                exerciseId = 1,
                setNumber = 1,
                totalSeconds = 90,
                remainingSeconds = 58,
                endsAtMillis = 0
            ),
            onAddTime = {},
            onSkip = {}
        )
    }
}
