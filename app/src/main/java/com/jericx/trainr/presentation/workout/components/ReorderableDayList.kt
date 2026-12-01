package com.jericx.trainr.presentation.workout.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import com.jericx.trainr.R
import com.jericx.trainr.domain.model.WorkoutDay
import com.jericx.trainr.domain.model.WorkoutStatus
import com.jericx.trainr.domain.unstuck.FinishKind
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.trainrColors
import com.jericx.trainr.presentation.workout.WeeklyPlanDay
import com.jericx.trainr.presentation.workout.util.WorkoutDateFormatter
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs

private const val LIFTED_SCALE = 1.02f
private const val LIFTED_ELEVATION = 12f
private val LIFTED_RULE = 2.dp
private val AUTO_SCROLL_STEP = 12.dp
private const val EDGE_FRACTION = 0.15f

internal fun autoScrollStep(pointerY: Float, viewportHeight: Float, maxStep: Float): Float {
    if (viewportHeight <= 0f) return 0f
    val edge = viewportHeight * EDGE_FRACTION
    return when {
        pointerY < edge -> -(edge - pointerY) / edge * maxStep
        pointerY > viewportHeight - edge ->
            (pointerY - (viewportHeight - edge)) / edge * maxStep
        else -> 0f
    }
}

// The weekday belongs to the slot rather than the session, so cards relabel as
// they settle. A finished session neither lifts nor lets anything cross it.
@Composable
fun ReorderableDayList(
    days: List<WeeklyPlanDay>,
    locale: Locale,
    onDayClick: (WorkoutDay) -> Unit,
    onMove: (from: Int, to: Int) -> Unit,
    modifier: Modifier = Modifier,
    canReorder: Boolean = true,
    // Without it a card cannot be dragged past the fold in one gesture.
    scrollState: ScrollState? = null,
    // The menu for a day's card and the colour its icon is drawn in, or null
    // where that day has nothing in it to offer.
    dayMenu: (@Composable (WeeklyPlanDay, Color) -> Unit)? = null,
    hasMenu: (WeeklyPlanDay) -> Boolean = { false }
) {
    val haptics = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val spacingPx = with(LocalDensity.current) { Spacing.medium.toPx() }
    val moveEarlier = stringResource(R.string.move_earlier)
    val moveLater = stringResource(R.string.move_later)
    val colors = MaterialTheme.trainrColors

    // Draft permutation while a card is in the air; the plan is told on lift.
    var order by remember(days) { mutableStateOf(days.indices.toList()) }
    var dragStartPosition by remember(days) { mutableIntStateOf(0) }
    var rawOffset by remember(days) { mutableFloatStateOf(0f) }
    val heights = remember(days) { mutableStateMapOf<Int, Float>() }

    // Outlives the reordered list a drop produces, so the card springs into its
    // new slot instead of appearing there.
    var draggedId by remember { mutableStateOf<Long?>(null) }
    val liftOffset = remember { Animatable(0f) }

    val cardTops = remember(days) { mutableStateMapOf<Int, Float>() }
    // Null, not 0f: zero reads as the top edge and scrolls the list away on lift.
    var pointerY by remember { mutableStateOf<Float?>(null) }
    val viewportHeight = LocalWindowInfo.current.containerSize.height.toFloat()
    val maxScrollStep = with(LocalDensity.current) { AUTO_SCROLL_STEP.toPx() }

    if (scrollState != null) {
        LaunchedEffect(draggedId) {
            val source = days.indexOfFirst { it.day.id == draggedId }
            if (source < 0) return@LaunchedEffect
            while (true) {
                withFrameNanos { }
                val finger = pointerY ?: continue
                val step = autoScrollStep(finger, viewportHeight, maxScrollStep)
                if (step == 0f) continue
                val scrolled = scrollState.scrollBy(step)
                if (scrolled == 0f) continue
                // The list moved under the finger, so the card has to keep up.
                rawOffset = settleIntoSlots(
                    source = source,
                    days = days,
                    heights = heights,
                    spacingPx = spacingPx,
                    offset = rawOffset + scrolled,
                    order = order,
                    onReorder = { order = it },
                    onCrossed = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                )
                liftOffset.snapTo(rawOffset)
            }
        }
    }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(Spacing.medium)
    ) {
        order.forEachIndexed { position, source ->
            val planDay = days[source]
            val movable = canReorder && !planDay.isFrozen
            val isDragged = draggedId == planDay.day.id

            key(planDay.day.id) {
                WorkoutDayCard(
                    weekday = WorkoutDateFormatter.formatWeekday(days[position].dateMillis, locale),
                    day = planDay.day,
                    isMissed = planDay.isMissed,
                    isPartlyDone = planDay.isPartlyDone,
                    finishedEarly = planDay.finishKind == FinishKind.PARTIAL,
                    isAdjusted = planDay.isAdjusted,
                    minutes = planDay.minutes,
                    tookMinutes = planDay.tookMinutes,
                    exerciseCount = planDay.exerciseCount,
                    equipment = planDay.equipment,
                    onClick = { onDayClick(planDay.day) },
                    menu = dayMenu?.takeIf { hasMenu(planDay) }?.let { menu ->
                        {
                            // The header turns dark once a workout is started,
                            // and the icon has to stay readable on it.
                            menu(
                                planDay,
                                if (planDay.day.status == WorkoutStatus.NOT_STARTED) {
                                    colors.onSurface
                                } else {
                                    colors.onSurfaceEmphasis
                                }
                            )
                        }
                    },
                    modifier = Modifier
                        .zIndex(if (isDragged) 1f else 0f)
                        .graphicsLayer {
                            if (isDragged) {
                                translationY = liftOffset.value
                                scaleX = LIFTED_SCALE
                                scaleY = LIFTED_SCALE
                                shadowElevation = LIFTED_ELEVATION
                                spotShadowColor = colors.shadowSpot
                                ambientShadowColor = colors.shadowSpot
                            }
                        }
                        // The drop shadow is transparent in dark, so the rule is
                        // the only cue left that the card is in the air.
                        .then(
                            if (isDragged) {
                                Modifier.border(
                                    LIFTED_RULE,
                                    colors.accentRule,
                                    MaterialTheme.shapes.medium
                                )
                            } else {
                                Modifier
                            }
                        )
                        .onGloballyPositioned { cardTops[source] = it.positionInRoot().y }
                        .onSizeChanged { heights[source] = it.height.toFloat() }
                        .semantics {
                            if (movable) {
                                customActions = listOfNotNull(
                                    CustomAccessibilityAction(moveEarlier) {
                                        onMove(position, position - 1)
                                        true
                                    }.takeIf { position > 0 },
                                    CustomAccessibilityAction(moveLater) {
                                        onMove(position, position + 1)
                                        true
                                    }.takeIf { position < days.lastIndex }
                                )
                            }
                        }
                        .then(
                            if (!movable) {
                                Modifier
                            } else {
                                Modifier.pointerInput(days) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { start ->
                                            draggedId = planDay.day.id
                                            dragStartPosition = order.indexOf(source)
                                            rawOffset = 0f
                                            pointerY = (cardTops[source] ?: 0f) + start.y
                                            scope.launch { liftOffset.snapTo(0f) }
                                            haptics.performHapticFeedback(
                                                HapticFeedbackType.LongPress
                                            )
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            rawOffset += amount.y
                                            pointerY = (cardTops[source] ?: 0f) +
                                                rawOffset + change.position.y
                                            rawOffset = settleIntoSlots(
                                                source = source,
                                                days = days,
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
                                            // The plan owns the order: a refused
                                            // move must not linger as a draft.
                                            order = days.indices.toList()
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
                                                draggedId = null
                                            }
                                        },
                                        onDragCancel = {
                                            pointerY = null
                                            order = days.indices.toList()
                                            scope.launch {
                                                liftOffset.animateTo(0f)
                                                draggedId = null
                                            }
                                        }
                                    )
                                }
                            }
                        )
                )
            }
        }
    }
}

// Loops because one drag event can cross more than one card; returns the
// leftover offset so the card stays under the finger.
private fun settleIntoSlots(
    source: Int,
    days: List<WeeklyPlanDay>,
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
        // A finished session, and any day already gone, holds its place.
        if (days[current[to]].isFrozen) break

        val step = (heights[current[to]] ?: return remaining) + spacingPx
        if (abs(remaining) < step / 2) break

        current = current.toMutableList().apply { add(to, removeAt(from)) }
        remaining -= if (remaining > 0) step else -step
        onReorder(current)
        onCrossed()
    }
    return remaining
}
