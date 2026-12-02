package com.jericx.trainr.presentation.common.components.layout

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.TrainrTheme
import com.jericx.trainr.presentation.common.theme.themedPainter
import com.jericx.trainr.presentation.common.theme.trainrColors

private val EmptyActions: @Composable RowScope.() -> Unit = {}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrainrTopBar(
    onBackClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    showLogo: Boolean = true,
    closeInsteadOfBack: Boolean = false,
    // A screen named in the bar rather than branded: the title takes the
    // logo's place.
    title: String? = null,
    actions: @Composable RowScope.() -> Unit = EmptyActions
) {
    // Compose gives no way to ask whether a slot is empty, hence the identity
    // check against the shared empty lambda.
    val hasActions = actions !== EmptyActions

    TopAppBar(
        navigationIcon = {
            if (onBackClick != null) {
                IconButton(onClick = onBackClick) {
                    Icon(
                        imageVector = if (closeInsteadOfBack) {
                            Icons.Filled.Close
                        } else {
                            Icons.AutoMirrored.Filled.ArrowBack
                        },
                        contentDescription = stringResource(
                            if (closeInsteadOfBack) R.string.close else R.string.back
                        ),
                        tint = MaterialTheme.trainrColors.onSurface
                    )
                }
            }
        },
        title = {
            if (title != null) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.trainrColors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
            } else if (showLogo) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center
                ) {
                    // The title centres between whatever icons are present, so
                    // the logo leans back when only one side carries one.
                    val lean = when {
                        onBackClick != null && !hasActions -> -Spacing.large
                        onBackClick == null && hasActions -> Spacing.large
                        else -> 0.dp
                    }
                    Image(
                        painter = themedPainter(R.drawable.img_trainr, R.drawable.img_trainr_night),
                        contentDescription = stringResource(R.string.trainr),
                        modifier = Modifier
                            .height(32.dp)
                            .offset(x = lean),
                        contentScale = ContentScale.FillHeight
                    )
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.trainrColors.surfacePage,
            navigationIconContentColor = MaterialTheme.trainrColors.onSurface
        ),
        modifier = modifier
    )
}

@Preview(showBackground = true)
@Composable
private fun TrainrTopBarPreview() {
    TrainrTheme {
        Column(
            verticalArrangement = Arrangement.spacedBy(Spacing.medium),
            modifier = Modifier.padding(Spacing.medium)
        ) {
            TrainrTopBar(onBackClick = {})
            TrainrTopBar(onBackClick = {}, showLogo = false)
        }
    }
}
