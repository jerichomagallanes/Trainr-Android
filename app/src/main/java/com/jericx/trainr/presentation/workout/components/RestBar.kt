package com.jericx.trainr.presentation.workout.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.model.RestTimerUi

// The rest between two sets, pinned under the workout so it is in the same
// place whichever movement is on screen. It starts itself when a set is
// ticked and leaves when it runs out, so the only things to press are the two
// that change it: more time, or none.
@Composable
fun RestBar(
    rest: RestTimerUi,
    onAddTime: () -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.trainrColors
    val remaining = stringResource(R.string.rest_remaining, rest.display)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(colors.trackEmpty)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(rest.fractionLeft.coerceIn(0f, 1f))
                    .height(3.dp)
                    .background(colors.brand)
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    // Read as one thing, and not announced every second: the
                    // end of the rest is what is announced.
                    .semantics(mergeDescendants = true) { contentDescription = remaining }
            ) {
                Text(
                    text = stringResource(R.string.rest_title).uppercase(),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceMuted
                )
                Text(
                    text = rest.display,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = colors.brandStrong
                )
            }

            RestAction(
                text = stringResource(R.string.rest_add_time),
                description = stringResource(R.string.rest_add_time_description),
                fill = Color.Transparent,
                ink = colors.onSurface,
                onClick = onAddTime
            )
            RestAction(
                text = stringResource(R.string.rest_skip),
                description = stringResource(R.string.rest_skip_description),
                fill = colors.brand,
                ink = colors.onBrand,
                onClick = onSkip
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
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .defaultMinSize(minWidth = ACTION_SIZE, minHeight = ACTION_SIZE)
            .clip(CircleShape)
            .background(fill)
            .clickable(role = Role.Button, onClickLabel = description, onClick = onClick)
            .semantics { contentDescription = description }
            .padding(horizontal = Spacing.card),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color = ink
        )
    }
}

private val ACTION_SIZE = 48.dp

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
