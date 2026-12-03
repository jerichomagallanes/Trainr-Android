package com.jericx.trainr.presentation.editing

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.trainrColors

// The lengths anyone rests for, in the steps anyone counts them in. Whatever a
// movement already has is offered too, so a rest the plan worked out is never
// missing from its own list.
internal fun restChoices(current: Int): List<Int> =
    (REST_CHOICES + current).distinct().sorted()

private val REST_CHOICES = listOf(0, 15, 30, 45, 60, 75, 90, 120, 150, 180, 240, 300)

@Composable
internal fun restText(seconds: Int): String {
    val minutes = seconds / SECONDS_PER_MINUTE
    val left = seconds % SECONDS_PER_MINUTE
    return when {
        seconds <= 0 -> stringResource(R.string.rest_off)
        minutes == 0 -> stringResource(R.string.rest_seconds_format, left)
        left == 0 -> stringResource(R.string.rest_minutes_format, minutes)
        else -> stringResource(R.string.rest_minutes_seconds_format, minutes, left)
    }
}

private const val SECONDS_PER_MINUTE = 60

// One row that says what the rest is and changes it: tap, choose, done.
@Composable
internal fun RestChoiceRow(
    seconds: Int,
    onChoose: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.trainrColors
    var isChoosing by remember { mutableStateOf(false) }
    val value = restText(seconds)
    val description = stringResource(R.string.rest_change_description, value)

    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.small)
                .clickable(role = Role.Button) { isChoosing = true }
                .heightIn(min = ROW_HEIGHT)
                .padding(horizontal = Spacing.extraSmall)
                .clearAndSetSemantics {
                    contentDescription = description
                    role = Role.Button
                    onClick {
                        isChoosing = true
                        true
                    }
                },
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_schedule),
                contentDescription = null,
                tint = colors.onSurfaceMuted,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.rest_between_sets),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = Spacing.extraSmall)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = colors.onSurface
            )
            Icon(
                imageVector = Icons.Filled.ArrowDropDown,
                contentDescription = null,
                tint = colors.onSurface
            )
        }

        DropdownMenu(
            expanded = isChoosing,
            onDismissRequest = { isChoosing = false },
            containerColor = colors.surfaceRaised,
            border = BorderStroke(1.dp, colors.raisedEdge)
        ) {
            restChoices(seconds).forEach { choice ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = restText(choice),
                            fontWeight = if (choice == seconds) FontWeight.SemiBold else null,
                            color = if (choice == seconds) colors.brandStrong else colors.onSurface
                        )
                    },
                    onClick = {
                        isChoosing = false
                        onChoose(choice)
                    }
                )
            }
        }
    }
}

private val ROW_HEIGHT = 44.dp
