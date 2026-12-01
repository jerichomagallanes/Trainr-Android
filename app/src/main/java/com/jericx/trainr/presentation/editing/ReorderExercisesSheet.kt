package com.jericx.trainr.presentation.editing

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.jericx.trainr.R
import com.jericx.trainr.domain.editing.DraftExercise
import com.jericx.trainr.presentation.common.components.core.TrainrButton
import com.jericx.trainr.presentation.common.theme.ComponentHeight
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.components.autoScrollStep
import kotlinx.coroutines.launch
import kotlin.math.abs

// Order is changed on a list of names, not on the cards: a card is a screen
// tall once it has five sets in it, and moving one past three others would be
// a drag across most of a workout. Here every movement is one short row.
//
// There is one way to move a row, and it is the handle. A handle drags the
// moment it is touched, so the rest of the row is left free to scroll the
// list; arrows beside it would be a second answer to the same question. A
// screen reader has no finger to drag with, and is given the two moves as
// actions on the row instead.
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReorderExercisesSheet(
    exercises: List<DraftExercise>,
    onMove: (from: Int, to: Int) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.trainrColors
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()
    val spacingPx = with(LocalDensity.current) { Spacing.small.toPx() }
    val maxScrollStep = with(LocalDensity.current) { AUTO_SCROLL_STEP.toPx() }

    // Draft permutation while a row is in the air; the workout is told on lift.
    var order by remember(exercises) { mutableStateOf(exercises.indices.toList()) }
    var dragStartPosition by remember(exercises) { mutableIntStateOf(0) }
    var rawOffset by remember(exercises) { mutableFloatStateOf(0f) }
    val heights = remember(exercises) { mutableStateMapOf<Int, Float>() }
    val rowTops = remember(exercises) { mutableStateMapOf<Int, Float>() }

    // Outlives the reordered list a drop produces, so the row springs into its
    // new place instead of appearing there.
    var draggedKey by remember { mutableStateOf<Int?>(null) }
    val liftOffset = remember { Animatable(0f) }

    // Null, not 0f: zero reads as the top edge and scrolls the list away on lift.
    var pointerY by remember { mutableStateOf<Float?>(null) }
    var viewportTop by remember { mutableFloatStateOf(0f) }
    var viewportHeight by remember { mutableFloatStateOf(0f) }

    // A long workout does not fit the sheet, and a row has to be able to
    // travel the whole of it in one gesture.
    LaunchedEffect(draggedKey) {
        val source = exercises.indexOfFirst { it.key == draggedKey }
        if (source < 0) return@LaunchedEffect
        while (true) {
            withFrameNanos { }
            val finger = pointerY ?: continue
            val step = autoScrollStep(finger - viewportTop, viewportHeight, maxScrollStep)
            if (step == 0f) continue
            val scrolled = scrollState.scrollBy(step)
            if (scrolled == 0f) continue
            // The list moved under the finger, so the row has to keep up.
            rawOffset = settle(
                source = source,
                heights = heights,
                spacingPx = spacingPx,
                offset = rawOffset + scrolled,
                order = order,
                onReorder = { order = it },
                onCrossed = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            )
            liftOffset.snapTo(rawOffset)
        }
    }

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
            verticalArrangement = Arrangement.spacedBy(Spacing.tight)
        ) {
            Text(
                text = stringResource(R.string.editor_reorder),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, lineHeight = 28.sp),
                color = colors.onSurface
            )
            Text(
                text = stringResource(R.string.editor_reorder_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted
            )

            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .onGloballyPositioned {
                        viewportTop = it.positionInRoot().y
                        viewportHeight = it.size.height.toFloat()
                    }
                    .verticalScroll(scrollState),
                verticalArrangement = Arrangement.spacedBy(Spacing.small)
            ) {
                order.forEachIndexed { position, source ->
                    val draft = exercises[source]
                    val isDragged = draggedKey == draft.key
                    val moveUp = stringResource(R.string.editor_move_up, draft.exercise.name)
                    val moveDown = stringResource(R.string.editor_move_down, draft.exercise.name)

                    key(draft.key) {
                        Row(
                            modifier = Modifier
                                .zIndex(if (isDragged) 1f else 0f)
                                .graphicsLayer {
                                    if (isDragged) {
                                        translationY = liftOffset.value
                                        shadowElevation = LIFTED_ELEVATION
                                        spotShadowColor = colors.shadowSpot
                                        ambientShadowColor = colors.shadowSpot
                                    }
                                }
                                .fillMaxWidth()
                                .heightIn(min = ComponentHeight.Large)
                                .clip(MaterialTheme.shapes.medium)
                                .background(colors.surfaceCard)
                                // The drop shadow is transparent in dark, so
                                // the rule is the cue that the row is in the air.
                                .border(
                                    if (isDragged) LIFTED_RULE else 1.dp,
                                    if (isDragged) colors.accentRule else colors.outlineControl,
                                    MaterialTheme.shapes.medium
                                )
                                .onGloballyPositioned { rowTops[source] = it.positionInRoot().y }
                                .onSizeChanged { heights[source] = it.height.toFloat() }
                                .semantics(mergeDescendants = true) {
                                    customActions = listOfNotNull(
                                        CustomAccessibilityAction(moveUp) {
                                            onMove(position, position - 1)
                                            true
                                        }.takeIf { position > 0 },
                                        CustomAccessibilityAction(moveDown) {
                                            onMove(position, position + 1)
                                            true
                                        }.takeIf { position < exercises.lastIndex }
                                    )
                                }
                                .padding(start = Spacing.card),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${position + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.onSurfaceMuted
                            )
                            Text(
                                text = draft.exercise.name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = colors.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(horizontal = Spacing.tight)
                            )
                            Icon(
                                imageVector = Icons.Filled.Menu,
                                // Named by the row's own actions, not here: a
                                // handle cannot be dragged by a screen reader.
                                contentDescription = null,
                                tint = colors.onSurfaceMuted,
                                modifier = Modifier
                                    .pointerInput(exercises) {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                draggedKey = draft.key
                                                dragStartPosition = order.indexOf(source)
                                                rawOffset = 0f
                                                pointerY = (rowTops[source] ?: 0f) + start.y
                                                scope.launch { liftOffset.snapTo(0f) }
                                                haptics.performHapticFeedback(
                                                    HapticFeedbackType.LongPress
                                                )
                                            },
                                            onDrag = { change, amount ->
                                                change.consume()
                                                rawOffset += amount.y
                                                pointerY = (rowTops[source] ?: 0f) +
                                                    rawOffset + change.position.y
                                                rawOffset = settle(
                                                    source = source,
                                                    heights = heights,
                                                    spacingPx = spacingPx,
                                                    offset = rawOffset,
                                                    order = order,
                                                    onReorder = { order = it },
                                                    onCrossed = {
                                                        haptics.performHapticFeedback(
                                                            HapticFeedbackType.TextHandleMove
                                                        )
                                                    }
                                                )
                                                scope.launch { liftOffset.snapTo(rawOffset) }
                                            },
                                            onDragEnd = {
                                                val to = order.indexOf(source)
                                                // The workout owns the order: the
                                                // draft is dropped once it is told.
                                                order = exercises.indices.toList()
                                                pointerY = null
                                                if (to != dragStartPosition) onMove(dragStartPosition, to)
                                                scope.launch {
                                                    liftOffset.animateTo(
                                                        targetValue = 0f,
                                                        animationSpec = spring(
                                                            dampingRatio = 0.75f,
                                                            stiffness = Spring.StiffnessMediumLow
                                                        )
                                                    )
                                                    draggedKey = null
                                                }
                                            },
                                            onDragCancel = {
                                                pointerY = null
                                                order = exercises.indices.toList()
                                                scope.launch {
                                                    liftOffset.animateTo(0f)
                                                    draggedKey = null
                                                }
                                            }
                                        )
                                    }
                                    .padding(Spacing.medium)
                                    .size(24.dp)
                            )
                        }
                    }
                }
            }

            TrainrButton(text = stringResource(R.string.done), onClick = onDismiss)
        }
    }
}

// Loops because one drag event can cross more than one row; returns the
// leftover offset so the row stays under the finger.
private fun settle(
    source: Int,
    heights: Map<Int, Float>,
    spacingPx: Float,
    offset: Float,
    order: List<Int>,
    onReorder: (List<Int>) -> Unit,
    onCrossed: () -> Unit
): Float {
    var remaining = offset
    var current = order
    while (true) {
        val from = current.indexOf(source)
        val to = if (remaining > 0) from + 1 else from - 1
        if (to !in current.indices) break

        val step = (heights[current[to]] ?: return remaining) + spacingPx
        if (abs(remaining) < step / 2) break

        current = current.toMutableList().apply { add(to, removeAt(from)) }
        remaining -= if (remaining > 0) step else -step
        onReorder(current)
        onCrossed()
    }
    return remaining
}

private val AUTO_SCROLL_STEP = 14.dp
private val LIFTED_RULE = 2.dp
private const val LIFTED_ELEVATION = 16f
