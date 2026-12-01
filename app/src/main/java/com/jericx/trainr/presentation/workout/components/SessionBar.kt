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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.model.SessionClockUi

// A workout under way, wherever the plan is being looked at from: which one it
// is, how long it has been going, and the way back into it. It stands where
// "Start today's workout" does, because with a session open that is no longer
// the next thing to do. The whole bar is the one control.
@Composable
fun SessionBar(
    title: String,
    seconds: Int,
    onResume: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.trainrColors
    val time = SessionClockUi.display(seconds)
    val description = stringResource(R.string.session_bar_description, title, time)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surfaceRaised)
            .clickable(onClick = onResume)
            // One thing to read, and not read out again every second.
            .clearAndSetSemantics {
                contentDescription = description
                role = Role.Button
                onClick { onResume(); true }
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(3.dp)
                .background(colors.brand)
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.screen, vertical = Spacing.small),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.extraSmall)
                ) {
                    Box(
                        modifier = Modifier
                            .size(DOT_SIZE)
                            .background(colors.brand, CircleShape)
                    )
                    Text(
                        text = stringResource(R.string.session_bar_title).uppercase(),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceMuted
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.tight)
                ) {
                    Text(
                        text = time,
                        // Figures of one width, so the time does not shuffle as it counts.
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = colors.brandStrong
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Box(
                modifier = Modifier
                    .defaultMinSize(minWidth = ACTION_SIZE, minHeight = ACTION_SIZE)
                    .clip(CircleShape)
                    .background(colors.brand)
                    .padding(horizontal = Spacing.card),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.session_bar_resume),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onBrand
                )
            }
        }
    }
}

private val DOT_SIZE = 8.dp
private val ACTION_SIZE = 48.dp

@Preview(showBackground = true)
@Composable
private fun SessionBarPreview() {
    TrainrTheme {
        SessionBar(title = "Full Body Strength", seconds = 754, onResume = {})
    }
}
