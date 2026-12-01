package com.jericx.trainr.presentation.workout

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.components.core.TrainrOptionRow
import com.jericx.trainr.presentation.common.components.core.TrainrQuietButton
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.util.WorkoutDateFormatter
import java.util.Locale

// What can be done to one workout as part of the plan. Each entry is present
// only when it can go ahead, so nothing in the menu ever answers with a
// refusal: a finished workout offers a copy and nothing that would change it.
@Composable
fun DayMenu(
    label: String,
    tint: Color,
    onEdit: (() -> Unit)?,
    onDuplicate: (() -> Unit)?,
    onDelete: (() -> Unit)?
) {
    val colors = MaterialTheme.trainrColors
    var expanded by remember { mutableStateOf(false) }

    Box {
        // The whole target is the button's own, not a small icon with a touch
        // area stretched around it: the card behind is tappable too, and a
        // touch that lands in a stretched margin goes to whatever was hit
        // squarely, which would open the workout instead of this menu.
        Box(
            modifier = Modifier
                .size(MENU_TARGET)
                .clip(CircleShape)
                .clickable(role = Role.Button) { expanded = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_more_horiz),
                contentDescription = label,
                tint = tint,
                modifier = Modifier.size(24.dp)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = colors.surfaceRaised,
            border = BorderStroke(1.dp, colors.raisedEdge)
        ) {
            onEdit?.let { edit ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.plan_edit_workout)) },
                    onClick = {
                        expanded = false
                        edit()
                    }
                )
            }
            onDuplicate?.let { duplicate ->
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.plan_duplicate_workout)) },
                    onClick = {
                        expanded = false
                        duplicate()
                    }
                )
            }
            onDelete?.let { delete ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = stringResource(R.string.plan_delete_workout),
                            color = colors.dangerInk
                        )
                    },
                    onClick = {
                        expanded = false
                        delete()
                    }
                )
            }
        }
    }
}

// Only days that can take a workout are listed, each by its name and its date:
// the question is never answered with "that day is taken".
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PickDaySheet(
    title: String,
    freeDays: List<FreeDay>,
    locale: Locale,
    onPick: (dayNumber: Int) -> Unit,
    onDismiss: () -> Unit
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
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = Spacing.screen)
                .padding(bottom = Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp),
                color = colors.onSurface
            )
            Text(
                text = stringResource(R.string.plan_pick_day_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted
            )
            freeDays.forEach { day ->
                TrainrOptionRow(
                    title = WorkoutDateFormatter.formatWeekday(day.dateMillis, locale),
                    description = WorkoutDateFormatter.formatMediumUtcDate(day.dateMillis, locale),
                    onClick = { onPick(day.dayNumber) }
                )
            }
            TrainrQuietButton(text = stringResource(R.string.cancel), onClick = onDismiss)
        }
    }
}

@Composable
fun DeleteWorkoutDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.plan_delete_title),
        message = stringResource(R.string.plan_delete_message, title),
        confirm = stringResource(R.string.plan_delete_confirm),
        isDestructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

@Composable
fun BuildMyOwnWeekDialog(removed: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.plan_build_own_title),
        message = pluralStringResource(R.plurals.plan_build_own_message, removed, removed),
        confirm = stringResource(R.string.plan_build_own_confirm),
        isDestructive = true,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

// Today's adjustment hides part of the workout. The editor shows all of it, so
// the adjustment goes first, and the client is told before it does.
@Composable
fun EditAdjustedWorkoutDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(R.string.plan_edit_adjusted_title),
        message = stringResource(R.string.plan_edit_adjusted_message),
        confirm = stringResource(R.string.plan_edit_adjusted_confirm),
        isDestructive = false,
        onConfirm = onConfirm,
        onDismiss = onDismiss
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String,
    isDestructive: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.trainrColors
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(text = title) },
        text = { Text(text = message) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    text = confirm,
                    color = if (isDestructive) colors.dangerInk else colors.brandStrong
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.cancel), color = colors.onSurface)
            }
        }
    )
}

// As tall as the two lines of text beside it, so a card with a menu is the
// same height as one without.
private val MENU_TARGET = 44.dp
