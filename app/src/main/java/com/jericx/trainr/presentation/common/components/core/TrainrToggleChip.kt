package com.jericx.trainr.presentation.common.components.core

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.text.BasicText
import com.jericx.trainr.presentation.common.theme.ComponentHeight
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.trainrColors

@Composable
fun TrainrToggleChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = ComponentHeight.Chip,
    horizontalPadding: Dp = Spacing.large,
    // A picture before the label, which also pulls the label to the start:
    // a thumbnail chip reads as a row, not a centred pill.
    leading: (@Composable () -> Unit)? = null,
    // An answer that cannot be changed. The chosen one keeps its look, so it
    // still says what was chosen; the others fade back.
    enabled: Boolean = true
) {
    val colors = MaterialTheme.trainrColors

    // A chip shorter than the 48dp touch target is grown to it and centred back
    // inside the height asked for here, which for an odd difference rounds half
    // a pixel the wrong way and leaves the chip hanging past the row it is in.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides Dp.Unspecified) {
        Surface(
            onClick = onClick,
            enabled = enabled,
            modifier = modifier
                .height(height)
                .alpha(if (enabled || selected) 1f else DISABLED_ALPHA),
            shape = MaterialTheme.shapes.medium,
            color = if (selected) colors.surfaceSelected else colors.surfaceCard,
            // The frames keep the outline on selected chips too.
            border = BorderStroke(1.dp, colors.outlineControl)
        ) {
            val label: @Composable () -> Unit = {
                BasicText(
                    text = text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontWeight = FontWeight.Medium,
                        color = if (selected) colors.onSurfaceSelected else colors.onSurface
                    ),
                    maxLines = if (leading == null) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                    // Phones narrower than the 412dp frame get a smaller label,
                    // never an ellipsis.
                    autoSize = TextAutoSize.StepBased(
                        minFontSize = 12.sp,
                        maxFontSize = 16.sp,
                        stepSize = 0.5.sp
                    )
                )
            }
            if (leading == null) {
                Box(
                    modifier = Modifier.padding(horizontal = horizontalPadding),
                    contentAlignment = Alignment.Center
                ) { label() }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxHeight()
                        .padding(horizontal = horizontalPadding),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.tight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    leading()
                    label()
                }
            }
        }
    }
}

private const val DISABLED_ALPHA = 0.45f

@Preview(showBackground = true)
@Composable
private fun TrainrToggleChipPreview() {
    TrainrTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.small),
            modifier = Modifier.padding(Spacing.medium)
        ) {
            TrainrToggleChip(text = "Metric", selected = true, onClick = {})
            TrainrToggleChip(text = "Imperial", selected = false, onClick = {})
        }
    }
}
