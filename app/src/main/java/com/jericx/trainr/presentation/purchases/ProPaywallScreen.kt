package com.jericx.trainr.presentation.purchases

import androidx.compose.foundation.background
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jericx.trainr.R
import com.jericx.trainr.presentation.common.components.core.TrainrButton
import com.jericx.trainr.presentation.common.components.layout.TrainrCappedScroll
import com.jericx.trainr.presentation.common.components.layout.TrainrScreenContent
import com.jericx.trainr.presentation.common.components.layout.TrainrTopBar
import com.jericx.trainr.presentation.common.components.typography.TrainrScreenTitle
import com.jericx.trainr.presentation.common.components.typography.TrainrSectionTitle
import com.jericx.trainr.presentation.common.theme.Spacing
import com.jericx.trainr.presentation.common.theme.scaledWithText
import com.jericx.trainr.presentation.common.theme.trainrColors

// Ours rather than the prebuilt one, so it uses the app's own tokens and is
// correct in light and dark for free, and so the full renewal price can be the
// largest element on each row — which Play requires in size as well as position.
@Composable
fun ProPaywallScreen(
    reason: PaywallReason?,
    plans: List<PaywallPlan>,
    selectedId: String?,
    isWorking: Boolean,
    @StringRes noticeRes: Int?,
    onSelect: (String) -> Unit,
    onBuy: () -> Unit,
    onRestore: () -> Unit,
    onNoticeShown: () -> Unit,
    onClose: () -> Unit,
    onOpenLink: (String) -> Unit
) {
    val colors = MaterialTheme.trainrColors
    val selected = plans.firstOrNull { it.id == selectedId }
    val window = with(LocalDensity.current) {
        LocalWindowInfo.current.containerSize.height.toDp()
    }

    // Paints its own ground: as a destination of its own there is nothing behind
    // it but the window, and the window does not follow the app's theme.
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfacePage)
    ) {
        TrainrTopBar(onBackClick = onClose, showLogo = false)
        TrainrScreenContent(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.pro_name).uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onBrand,
                modifier = Modifier
                    .clip(RoundedCornerShape(Spacing.extraSmall))
                    .background(colors.brandLarge)
                    .padding(horizontal = Spacing.extraSmall, vertical = 3.dp)
            )
            TrainrScreenTitle(text = stringResource(R.string.pro_full_access))
            Column(
                modifier = Modifier.padding(top = Spacing.section),
                verticalArrangement = Arrangement.spacedBy(Spacing.medium)
            ) {
                if (reason != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(Spacing.extraSmall)) {
                        Icon(
                            painter = painterResource(reason.icon),
                            contentDescription = null,
                            tint = colors.brandStrong,
                            modifier = Modifier.size(REASON_ICON)
                        )
                        TrainrSectionTitle(text = stringResource(reason.heading))
                        Text(
                            text = stringResource(reason.detail),
                            style = MaterialTheme.typography.bodyLarge,
                            color = colors.onSurfaceMuted
                        )
                        Text(
                            text = stringResource(reason.freeLimit),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceMuted
                        )
                    }
                    Text(
                        text = stringResource(R.string.pro_and_more),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface
                    )
                } else {
                    Text(
                        text = stringResource(R.string.pro_free_limit),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted
                    )
                }
                (reason?.others ?: PaywallReason.entries).forEach { feature ->
                    Feature(
                        iconRes = feature.icon,
                        heading = stringResource(feature.heading),
                        detail = stringResource(feature.detail)
                    )
                }
                Feature(
                    iconRes = R.drawable.ic_ads_off,
                    heading = stringResource(R.string.pro_feature_ads_title),
                    detail = stringResource(R.string.pro_feature_ads_body)
                )
                Feature(
                    iconRes = R.drawable.ic_favorite,
                    heading = stringResource(R.string.pro_feature_support_title),
                    detail = stringResource(R.string.pro_feature_support_body)
                )
            }
            Comparison()
            Questions()
            Column(
                modifier = Modifier.padding(top = Spacing.sectionGap),
                verticalArrangement = Arrangement.spacedBy(Spacing.small)
            ) {
                // The full disclosure lives here rather than under the button:
                // it runs to several lines, and the purchase bar is pinned.
                if (selected == null || selected.renews) {
                    Text(
                        text = stringResource(R.string.pro_renewal_google),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceMuted
                    )
                }
                Text(
                    text = stringResource(R.string.pro_support_trouble),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(Spacing.medium)) {
                    Text(
                        text = stringResource(R.string.pro_restore),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.brandStrong,
                        modifier = Modifier.clickable(enabled = !isWorking, onClick = onRestore)
                    )
                    Text(
                        text = stringResource(R.string.pro_terms),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.brandStrong,
                        modifier = Modifier.clickable { onOpenLink(ProLinks.TERMS) }
                    )
                    Text(
                        text = stringResource(R.string.pro_privacy),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.brandStrong,
                        modifier = Modifier.clickable { onOpenLink(ProLinks.PRIVACY) }
                    )
                }
            }
        }
        PurchaseBar(
            plans = plans,
            selected = selected,
            isWorking = isWorking,
            onSelect = onSelect,
            onBuy = onBuy,
            onClose = onClose,
            barCeiling = window * BAR_SHARE,
            offerCeiling = window * OFFER_SHARE
        )
        ProNoticeDialog(noticeRes = noticeRes, onDismiss = onNoticeShown)
    }
}

// Free against Pro, line by line, for anyone who would rather read a table than
// a list of promises.
@Composable
private fun Comparison() {
    val colors = MaterialTheme.trainrColors

    Column(
        modifier = Modifier.padding(top = Spacing.sectionGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.small)
    ) {
        TrainrSectionTitle(text = stringResource(R.string.pro_compare_title))
        Row(modifier = Modifier.fillMaxWidth()) {
            Spacer(modifier = Modifier.weight(1f))
            ColumnHead(stringResource(R.string.pro_compare_free), isPro = false)
            ColumnHead(stringResource(R.string.pro_compare_pro), isPro = true)
        }
        val freeHead = stringResource(R.string.pro_compare_free)
        val proHead = stringResource(R.string.pro_compare_pro)
        val rowFormat = stringResource(R.string.pro_compare_row)
        COMPARISON.forEach { row ->
            // A tick on its own belongs to no column, so the whole line is read
            // as one sentence rather than three unrelated elements.
            val spoken = comparisonRowLabel(
                feature = stringResource(row.label),
                freeHead = freeHead,
                free = markWord(row.free),
                proHead = proHead,
                pro = markWord(row.pro),
                format = rowFormat
            )
            Column {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.outlineDivider)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Spacing.small)
                        .clearAndSetSemantics { contentDescription = spoken },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(row.label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    MarkCell(row.free)
                    MarkCell(row.pro)
                }
            }
        }
    }
}

private data class ComparisonRow(
    @StringRes val label: Int,
    val free: Mark,
    val pro: Mark
)

private sealed interface Mark {
    data object Yes : Mark
    data object No : Mark
    data class Count(@StringRes val res: Int) : Mark
}

// "Unlimited" was three promises the app does not keep. A new week is offered
// once the current one is finished or over, so "every week" is exactly what Pro
// gets and is what the plan screen already enforces. Rewriting and starting
// again are things Pro can do, which a tick says without promising infinity —
// and without it, a fair-use limit later would be retracting a promise.
private val COMPARISON = listOf(
    ComparisonRow(R.string.pro_compare_logging, Mark.Yes, Mark.Yes),
    ComparisonRow(R.string.pro_compare_own, Mark.Yes, Mark.Yes),
    ComparisonRow(R.string.pro_compare_timer, Mark.Yes, Mark.Yes),
    ComparisonRow(R.string.pro_compare_history, Mark.Yes, Mark.Yes),
    ComparisonRow(
        R.string.pro_compare_generated,
        Mark.Count(R.string.pro_compare_one),
        Mark.Count(R.string.pro_compare_every_week)
    ),
    ComparisonRow(R.string.pro_compare_repeat, Mark.Yes, Mark.Yes),
    ComparisonRow(R.string.pro_compare_rewrite, Mark.No, Mark.Yes),
    ComparisonRow(R.string.pro_compare_fresh, Mark.No, Mark.Yes),
    ComparisonRow(
        R.string.pro_compare_adjust,
        Mark.Count(R.string.pro_compare_one),
        Mark.Yes
    ),
    ComparisonRow(R.string.pro_compare_ads, Mark.No, Mark.Yes)
)

@Composable
private fun ColumnHead(text: String, isPro: Boolean) {
    val colors = MaterialTheme.trainrColors
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        color = if (isPro) colors.brandStrong else colors.onSurfaceMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(MARK_WIDTH)
    )
}

@Composable
private fun markWord(mark: Mark): String = stringResource(
    when (mark) {
        Mark.Yes -> R.string.pro_compare_yes
        Mark.No -> R.string.pro_compare_no
        is Mark.Count -> mark.res
    }
)

internal fun comparisonRowLabel(
    feature: String,
    freeHead: String,
    free: String,
    proHead: String,
    pro: String,
    format: String
): String = String.format(format, feature, freeHead, free, proHead, pro)

@Composable
private fun MarkCell(mark: Mark) {
    val colors = MaterialTheme.trainrColors
    Text(
        text = when (mark) {
            Mark.Yes -> "\u2713"
            Mark.No -> "\u2715"
            is Mark.Count -> stringResource(mark.res)
        },
        style = when (mark) {
            is Mark.Count -> MaterialTheme.typography.bodySmall
            else -> MaterialTheme.typography.labelLarge
        },
        color = if (mark == Mark.Yes) colors.statusDoneInk else colors.onSurfaceMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier.width(MARK_WIDTH)
    )
}

// Answered on the paywall rather than in a support inbox: every one of these
// was a question someone would otherwise have to buy to find out.
@Composable
private fun Questions() {
    val colors = MaterialTheme.trainrColors
    var open by remember { mutableStateOf<Int?>(null) }
    val questions = listOf(
        R.string.pro_faq_includes_q to R.string.pro_faq_includes_a,
        R.string.pro_faq_free_q to R.string.pro_faq_free_a,
        R.string.pro_faq_human_q to R.string.pro_faq_human_a,
        R.string.pro_faq_renew_q to R.string.pro_faq_renew_a,
        R.string.pro_faq_cancel_q to R.string.pro_faq_cancel_a,
        R.string.pro_faq_devices_q to R.string.pro_faq_devices_a_google
    )

    Column(
        modifier = Modifier.padding(top = Spacing.sectionGap),
        verticalArrangement = Arrangement.spacedBy(Spacing.small)
    ) {
        TrainrSectionTitle(text = stringResource(R.string.pro_questions))
        questions.forEach { (question, answer) ->
            val isOpen = open == question
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .background(colors.surfaceSunken)
                    .clickable { open = if (isOpen) null else question }
                    .padding(Spacing.card),
                verticalArrangement = Arrangement.spacedBy(Spacing.small)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(
                        text = stringResource(question),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_keyboard_arrow_up),
                        contentDescription = null,
                        tint = colors.onSurfaceMuted,
                        modifier = Modifier
                            .size(CHEVRON)
                            .rotate(if (isOpen) 0f else 180f)
                    )
                }
                if (isOpen) {
                    Text(
                        text = stringResource(answer),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceMuted
                    )
                }
            }
        }
    }
}

private val MARK_WIDTH = 72.dp
private val REASON_ICON = 30.dp
private val CHEVRON = 24.dp
private val PLAN_MIN_WIDTH = 84.dp

// The list of plans is the one part of the pinned bar that grows without bound,
// so it is the part held to a share of the screen — a sixth of it. Everything
// below the list is laid out after it and is never scrolled out of the bar. The
// bar keeps a ceiling of its own so it can never take the page from the screen
// it belongs to; a third, which a previous slice gave every bar, cut the
// subscribe button in half at the largest text setting.
private const val BAR_SHARE = 0.5f
private const val OFFER_SHARE = 1f / 6f

@Composable
private fun Feature(@DrawableRes iconRes: Int, heading: String, detail: String) {
    val colors = MaterialTheme.trainrColors
    Row(
        horizontalArrangement = Arrangement.spacedBy(Spacing.small),
        verticalAlignment = Alignment.Top
    ) {
        FeatureGlyph(iconRes)
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = heading,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceMuted
            )
        }
    }
}

@Composable
private fun PurchaseBar(
    plans: List<PaywallPlan>,
    selected: PaywallPlan?,
    isWorking: Boolean,
    onSelect: (String) -> Unit,
    onBuy: () -> Unit,
    onClose: () -> Unit,
    barCeiling: Dp,
    offerCeiling: Dp
) {
    val colors = MaterialTheme.trainrColors

    TrainrCappedScroll(
        ceiling = barCeiling,
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surfacePanel)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.large),
            verticalArrangement = Arrangement.spacedBy(Spacing.small)
        ) {
            // The offer gives way first, so the button, the price under it and the
            // way out are in the bar whatever the text setting does to the cards.
            TrainrCappedScroll(ceiling = offerCeiling) {
                if (plans.isEmpty()) {
                    Text(
                        text = stringResource(R.string.pro_unavailable),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceMuted
                    )
                } else {
                    PlanChooser(plans = plans, selected = selected, onSelect = onSelect)
                }
            }
            TrainrButton(
                text = callToAction(selected),
                onClick = onBuy,
                enabled = selected != null && !isWorking,
                modifier = Modifier.fillMaxWidth()
            )
            // Nothing for a lifetime purchase, which never renews, and naming the
            // trial where one exists: an introductory offer has to say what it
            // costs once it ends.
            renewalNote(selected)?.let { note ->
                Text(
                    text = note,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = stringResource(R.string.pro_not_now),
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onClose)
            )
        }
    }
}

@Composable
private fun callToAction(selected: PaywallPlan?): String = when {
    selected == null -> stringResource(R.string.pro_subscribe)
    !selected.renews -> stringResource(R.string.pro_buy_lifetime)
    selected.trial != null -> stringResource(R.string.pro_start_trial)
    else -> stringResource(R.string.pro_subscribe_to, stringResource(selected.termRes))
}

// The trial takes the strip where there is one, and the saving moves down to
// a line of its own under the billing term rather than disappearing.
@Composable
private fun PaywallPlan.banner(): String? = when {
    trial != null -> stringResource(R.string.pro_trial_badge, trial)
    savePercent != null -> stringResource(R.string.pro_save_percent, savePercent)
    else -> null
}

@Composable
private fun PaywallPlan.savingLine(): String? =
    savePercent?.takeIf { trial != null }?.let { stringResource(R.string.pro_save_percent, it) }

@Composable
private fun renewalNote(selected: PaywallPlan?): String? = when {
    selected != null && !selected.renews -> null
    selected?.trial != null -> stringResource(R.string.pro_trial_then, selected.trial, selected.price)
    else -> stringResource(R.string.pro_cancel_anytime)
}

// Side by side while every card still has room for its own words; once the text
// setting takes that away they stack full width, where a price has the whole
// line and nothing has to be broken or cut.
@Composable
private fun PlanChooser(
    plans: List<PaywallPlan>,
    selected: PaywallPlan?,
    onSelect: (String) -> Unit
) {
    BoxWithConstraints {
        val abreast = PLAN_MIN_WIDTH.scaledWithText() * plans.size +
            Spacing.small * (plans.size - 1) <= maxWidth

        if (abreast) {
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.small)) {
                plans.forEach { plan ->
                    PlanCard(
                        plan = plan,
                        isSelected = plan.id == selected?.id,
                        onClick = { onSelect(plan.id) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.small)) {
                plans.forEach { plan ->
                    PlanCard(
                        plan = plan,
                        isSelected = plan.id == selected?.id,
                        onClick = { onSelect(plan.id) },
                        stacked = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// The price shares the term's line while the term and what it bills still have
// room for their own words on it, and takes a line of its own once they do not:
// a price is measured before the weighted column beside it and takes its whole
// width out of it, and a term broken mid-word is a plan the screen has not
// stated.
@Composable
private fun StackedPlan(plan: PaywallPlan, ink: Color, subdued: Color, accent: Color) {
    val term = stringResource(plan.termRes)
    val billing = stringResource(plan.billingRes)
    val saving = plan.savingLine()
    val priceStyle = MaterialTheme.typography.titleSmall
    val measurer = rememberTextMeasurer()

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.small, horizontal = Spacing.card)
    ) {
        val wanted = with(LocalDensity.current) {
            maxOf(
                measurer.measure(term, MaterialTheme.typography.labelMedium).size.width,
                measurer.measure(billing, MaterialTheme.typography.bodySmall).size.width,
                measurer.measure(saving.orEmpty(), MaterialTheme.typography.bodySmall).size.width
            ).toDp() + measurer.measure(plan.price, priceStyle).size.width.toDp()
        }

        if (wanted + Spacing.small <= maxWidth) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Spacing.small),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PlanTerms(term, billing, saving, ink, subdued, accent, Modifier.weight(1f))
                Text(text = plan.price, style = priceStyle, color = ink)
            }
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                PlanTerms(term, billing, saving, ink, subdued, accent)
                Text(text = plan.price, style = priceStyle, color = ink)
            }
        }
    }
}

@Composable
private fun PlanTerms(
    term: String,
    billing: String,
    saving: String?,
    ink: Color,
    subdued: Color,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(text = term, style = MaterialTheme.typography.labelMedium, color = ink)
        Text(text = billing, style = MaterialTheme.typography.bodySmall, color = subdued)
        saving?.let { Text(text = it, style = MaterialTheme.typography.bodySmall, color = accent) }
    }
}

@Composable
private fun PlanCard(
    plan: PaywallPlan,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    stacked: Boolean = false
) {
    val colors = MaterialTheme.trainrColors
    val ink = if (isSelected) colors.onSurfaceSelected else colors.onSurface
    val subdued = if (isSelected) colors.onSurfaceSelected else colors.onSurfaceMuted
    val accent = if (isSelected) colors.onSurfaceSelected else colors.brandStrong

    Column(
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .background(if (isSelected) colors.surfaceSelected else colors.surfaceCard)
            .border(1.dp, if (isSelected) colors.brandLarge else colors.outlineControl,
                MaterialTheme.shapes.medium)
            .clickable(onClick = onClick)
    ) {
        plan.banner()?.let { banner ->
            Text(
                text = banner,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onBrand,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.brandLarge)
                    .padding(vertical = 3.dp)
            )
        }
        if (stacked) {
            StackedPlan(plan = plan, ink = ink, subdued = subdued, accent = accent)
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = Spacing.small, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(plan.termRes),
                    style = MaterialTheme.typography.labelMedium,
                    color = ink
                )
                Text(text = plan.price, style = MaterialTheme.typography.titleSmall, color = ink)
                Text(
                    text = stringResource(plan.billingRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = subdued
                )
                plan.savingLine()?.let { saving ->
                    Text(text = saving, style = MaterialTheme.typography.bodySmall, color = accent)
                }
            }
        }
    }
}
