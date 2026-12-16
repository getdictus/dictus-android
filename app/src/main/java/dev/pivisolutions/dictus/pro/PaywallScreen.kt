package dev.pivisolutions.dictus.pro

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.premium.ProOffers
import dev.pivisolutions.dictus.core.premium.ProPaywallPlans
import dev.pivisolutions.dictus.core.premium.ProPlan
import dev.pivisolutions.dictus.core.premium.ProPlanPeriod
import dev.pivisolutions.dictus.core.premium.ProProductId
import dev.pivisolutions.dictus.core.premium.ProPurchaseState
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors

/** The paywall, reading [PaywallViewModel]. */
@Composable
fun PaywallRoute(onClose: () -> Unit, viewModel: PaywallViewModel) {
    val state by viewModel.state.collectAsState()
    val context = LocalContext.current
    val markRedeemOpened = rememberStoreReturn(onReturn = viewModel::onReturnFromStore)
    val redeemUrl = stringResource(R.string.paywall_redeem_url)
    PaywallScreen(
        state = state,
        onClose = onClose,
        onSelect = viewModel::select,
        onShowAllPlans = viewModel::showAllPlans,
        onPurchase = { (context as? Activity)?.let(viewModel::purchase) },
        onRestore = viewModel::restore,
        onRedeem = {
            markRedeemOpened()
            context.startActivity(Intent(Intent.ACTION_VIEW, redeemUrl.toUri()))
        },
        onDismissOutcome = viewModel::clearPurchaseState,
        onSuccessContinue = {
            viewModel.clearPurchaseState()
            onClose()
        },
    )
}

/**
 * « Saisir un code » leaves for the Play Store: back in Dictus, [onReturn] reads the purchases
 * again. Returns what marks the page as opened.
 *
 * The flag is saveable, so an activity recreated while the Play Store page is open still refreshes
 * on return. It is not the effect's key: a new key registers a new observer, which gets ON_RESUME
 * at once while the activity has not paused yet, and the refresh ran before the Play Store page
 * even opened, none after (#5, CodeRabbit). One observer reads the flag at each real resume.
 */
@Composable
internal fun rememberStoreReturn(onReturn: () -> Unit): () -> Unit {
    var opened by rememberSaveable { mutableStateOf(false) }
    val currentOnReturn by rememberUpdatedState(onReturn)
    LifecycleResumeEffect(Unit) {
        if (opened) {
            opened = false
            currentOnReturn()
        }
        onPauseOrDispose {}
    }
    return remember { { opened = true } }
}

/**
 * The Dictus Pro paywall (#5), laid out as iOS `PaywallView`'s sales layout
 * (DictusApp/Views/PaywallView.swift, PaywallSalesSections.swift, #913): the cross floating top
 * left, the hero without its tagline, « Toute la puissance de votre voix », one checkmark line per
 * Pro feature Android has, the yearly and lifetime plans as radio rows with the monthly behind
 * « Voir toutes les formules », then the pinned footer: « Continuer avec Dictus Pro », the billed
 * price, « Restaurer les achats · Saisir un code », « Conditions d'utilisation · Confidentialité ».
 *
 * Every price is the store's ([ProPlan.formattedPrice]). With nothing to sell yet, the plans give
 * way to one line saying so, and the CTA stays disabled on « … », as iOS before StoreKit answers.
 */
@Composable
fun PaywallScreen(
    state: PaywallViewModel.State,
    onClose: () -> Unit,
    onSelect: (String) -> Unit,
    onShowAllPlans: () -> Unit,
    onPurchase: () -> Unit,
    onRestore: () -> Unit,
    onRedeem: () -> Unit,
    onDismissOutcome: () -> Unit,
    onSuccessContinue: () -> Unit,
) {
    val purchased = state.purchase == ProPurchaseState.Purchased
    BackHandler(onBack = if (purchased) onSuccessContinue else onClose)
    val context = LocalContext.current
    val termsUrl = stringResource(R.string.settings_terms_url)
    val privacyUrl = stringResource(R.string.settings_privacy_url)
    fun open(url: String) = context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("paywall"),
    ) {
        // The sales content or the thank-you screen, never both: under the success screen, its
        // hidden Restore and CTA still took taps (#5, CodeRabbit).
        if (purchased) {
            PurchaseSuccess(onContinue = onSuccessContinue)
            return@Box
        }
        // Sales-only, so a purchase settling while it is open (a pending payment) disposes it
        // with the sales page instead of leaving it over the thank-you screen (#5, review).
        var showsLifetimeTerms by rememberSaveable { mutableStateOf(false) }
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // The cross floats over the content; the hero starts below it, as on iOS.
                Spacer(modifier = Modifier.height(52.dp))
                ProHubHero(showsTagline = false)
                Spacer(modifier = Modifier.height(18.dp))
                Text(
                    text = stringResource(R.string.paywall_headline),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                )
                Spacer(modifier = Modifier.height(22.dp))
                FeatureList()
                Spacer(modifier = Modifier.height(22.dp))
                PlanSelector(state, onSelect, onShowAllPlans, onLifetimeInfo = { showsLifetimeTerms = true })
                Spacer(modifier = Modifier.height(12.dp))
            }
            PurchaseFooter(
                state = state,
                onPurchase = onPurchase,
                onRestore = onRestore,
                onRedeem = onRedeem,
                onTerms = { open(termsUrl) },
                onPrivacy = { open(privacyUrl) },
            )
        }
        CloseButton(
            onClick = onClose,
            modifier = Modifier.statusBarsPadding().padding(start = 16.dp, top = 4.dp),
            testTag = "paywall_close",
        )
        if (showsLifetimeTerms) {
            AlertDialog(
                onDismissRequest = { showsLifetimeTerms = false },
                title = { Text(stringResource(R.string.paywall_plan_lifetime)) },
                text = { Text(stringResource(R.string.paywall_lifetime_terms)) },
                confirmButton = {
                    TextButton(onClick = { showsLifetimeTerms = false }) { Text(stringResource(R.string.paywall_ok)) }
                },
            )
        }
    }
    val failure = state.purchase as? ProPurchaseState.Failed
    if (failure != null) {
        AlertDialog(
            onDismissRequest = onDismissOutcome,
            title = { Text(stringResource(R.string.paywall_error_title)) },
            text = { Text(stringResource(R.string.paywall_error_body, failure.code)) },
            confirmButton = { TextButton(onClick = onDismissOutcome) { Text(stringResource(R.string.paywall_ok)) } },
        )
    }
}

/**
 * iOS `PaywallFeatureList`: a blue checkmark and a name per feature. Informational, not tappable.
 * Only the features Android has (`ProHub.listedFeatures`): no Smart Modes line before #205.
 */
@Composable
private fun FeatureList() {
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            R.string.pro_feature_history,
            R.string.paywall_feature_vocabulary,
            R.string.paywall_feature_voice_notes,
        ).forEach { title ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Check,
                    contentDescription = null,
                    tint = DictusColors.Accent,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = stringResource(title),
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

/** iOS `planSelector`: yearly, then the monthly once revealed, then the lifetime and its scope. */
@Composable
private fun PlanSelector(
    state: PaywallViewModel.State,
    onSelect: (String) -> Unit,
    onShowAllPlans: () -> Unit,
    onLifetimeInfo: () -> Unit,
) {
    when (state.offers) {
        ProOffers.Unavailable -> {
            Text(
                text = stringResource(R.string.paywall_unavailable),
                color = LocalDictusColors.current.textSecondary,
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().testTag("paywall_unavailable"),
            )
            return
        }
        ProOffers.Loading -> {
            CircularProgressIndicator(color = DictusColors.Accent, modifier = Modifier.size(28.dp))
            return
        }
        is ProOffers.Loaded -> Unit
    }
    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        state.visibleRows.forEach { plan ->
            PlanRow(
                plan = plan,
                title = stringResource(plan.titleRes),
                detail = when (plan.productId) {
                    ProProductId.YEARLY -> stringResource(
                        R.string.paywall_per_month_equivalent,
                        ProPaywallPlans.perMonthEquivalent(plan, currentLocale()),
                    )
                    ProProductId.LIFETIME -> stringResource(R.string.paywall_one_time_payment)
                    else -> null
                },
                badge = state.yearlyDiscountPercent
                    ?.takeIf { plan.productId == ProProductId.YEARLY }
                    ?.let { stringResource(R.string.paywall_discount_badge, it) },
                isSelected = plan.productId == state.selectedId,
                onSelect = { onSelect(plan.productId) },
            )
            if (plan.productId == ProProductId.LIFETIME) {
                // Always laid out, shown by opacity only, so selecting a plan moves nothing (#913).
                LifetimeScopeLine(visible = state.selectedId == ProProductId.LIFETIME, onInfo = onLifetimeInfo)
            }
        }
        if (state.showsSeeAllPlansLink) {
            Text(
                text = stringResource(R.string.paywall_see_all_plans),
                color = DictusColors.Accent,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onShowAllPlans)
                    .padding(vertical = 6.dp)
                    .testTag("paywall_see_all_plans"),
            )
        }
    }
}

/** iOS `PaywallPlanRow`: a radio, the name and its badge, the price over its detail. */
@Composable
private fun PlanRow(
    plan: ProPlan,
    title: String,
    detail: String?,
    badge: String?,
    isSelected: Boolean,
    onSelect: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surface)
            .border(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) DictusColors.Accent else LocalDictusColors.current.textSecondary.copy(alpha = 0.25f),
                shape = shape,
            )
            .clickable(role = Role.RadioButton, onClick = onSelect)
            .semantics { selected = isSelected }
            .padding(horizontal = 14.dp, vertical = 8.dp)
            .testTag("paywall_plan_${plan.productId.substringAfterLast('.')}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Radio(isSelected)
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        if (badge != null) {
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = badge,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(DictusColors.Accent)
                    .padding(horizontal = 7.dp, vertical = 2.dp),
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Spacer(modifier = Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = priceLabel(plan),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 19.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
            if (detail != null) {
                Text(
                    text = detail,
                    color = LocalDictusColors.current.textSecondary,
                    fontSize = 13.sp,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Radio(isSelected: Boolean) {
    Box(
        modifier = Modifier
            .size(22.dp)
            .border(
                2.dp,
                if (isSelected) DictusColors.Accent else LocalDictusColors.current.textSecondary.copy(alpha = 0.5f),
                CircleShape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (isSelected) Box(modifier = Modifier.size(12.dp).clip(CircleShape).background(DictusColors.Accent))
    }
}

/** iOS `lifetimeScopeLine`: what the lifetime covers, its ⓘ opening the full sentence. */
@Composable
private fun LifetimeScopeLine(visible: Boolean, onInfo: () -> Unit) {
    val description = stringResource(R.string.paywall_lifetime_terms_cd)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (visible) 1f else 0f)
            .then(if (visible) Modifier.clickable(role = Role.Button, onClick = onInfo) else Modifier)
            .semantics { if (visible) contentDescription = description }
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.paywall_lifetime_scope),
            color = LocalDictusColors.current.textSecondary,
            fontSize = 12.sp,
            modifier = Modifier.weight(1f),
        )
        Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = LocalDictusColors.current.textSecondary,
            modifier = Modifier.size(16.dp),
        )
    }
}

/** iOS `purchaseFooter`: pinned under the scrolling content. */
@Composable
private fun PurchaseFooter(
    state: PaywallViewModel.State,
    onPurchase: () -> Unit,
    onRestore: () -> Unit,
    onRedeem: () -> Unit,
    onTerms: () -> Unit,
    onPrivacy: () -> Unit,
) {
    val selected = state.selectedPlan
    val purchasing = state.purchase == ProPurchaseState.Purchasing
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Button(
            onClick = onPurchase,
            enabled = selected != null && !purchasing,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = DictusColors.Accent,
                contentColor = Color.White,
                disabledContainerColor = DictusColors.Accent.copy(alpha = 0.5f),
                disabledContentColor = Color.White.copy(alpha = 0.8f),
            ),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).testTag("paywall_cta"),
        ) {
            if (purchasing) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
            } else {
                Text(text = stringResource(R.string.paywall_cta), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Text(
            text = billingLine(selected),
            color = LocalDictusColors.current.textSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        if (state.purchase == ProPurchaseState.Pending) {
            Text(
                text = stringResource(R.string.paywall_pending),
                color = DictusColors.Accent,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp).testTag("paywall_pending"),
            )
        }
        val restoreDescription = stringResource(R.string.paywall_restore_cd)
        Row(modifier = Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            FooterAction(
                text = stringResource(R.string.paywall_restore),
                onClick = onRestore,
                modifier = Modifier.semantics { contentDescription = restoreDescription }.testTag("paywall_restore"),
            )
            Text(text = "·", color = LocalDictusColors.current.textSecondary, fontSize = 14.sp)
            FooterAction(
                text = stringResource(R.string.paywall_redeem),
                onClick = onRedeem,
                modifier = Modifier.testTag("paywall_redeem"),
            )
        }
        LegalLinks(onTerms = onTerms, onPrivacy = onPrivacy, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
private fun FooterAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = DictusColors.Accent,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

/** iOS `PurchaseSuccessView`: the thank-you screen over the paywall, Continue closes both. */
@Composable
private fun PurchaseSuccess(onContinue: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 32.dp)
            .testTag("paywall_success"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = DictusColors.Success,
            modifier = Modifier.size(72.dp),
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.paywall_success_title),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.paywall_success_body),
            color = LocalDictusColors.current.textSecondary,
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(32.dp))
        Button(
            onClick = onContinue,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = DictusColors.Accent, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
        ) {
            Text(text = stringResource(R.string.paywall_success_continue), fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The price with its period, « 39,99 €/an », iOS `priceString(for:)`. */
@Composable
private fun priceLabel(plan: ProPlan): String = when (plan.period) {
    ProPlanPeriod.YEARLY -> stringResource(R.string.paywall_price_per_year, plan.formattedPrice)
    ProPlanPeriod.MONTHLY -> stringResource(R.string.paywall_price_per_month, plan.formattedPrice)
    ProPlanPeriod.UNLABELLED -> plan.formattedPrice
}

/** iOS `billingLine`: what the CTA charges, « … » until a plan is there. */
@Composable
private fun billingLine(plan: ProPlan?): String = when {
    plan == null -> "…"
    plan.productId == ProProductId.LIFETIME ->
        stringResource(R.string.paywall_billing_one_time, priceLabel(plan))
    else -> stringResource(R.string.paywall_billing_subscription, priceLabel(plan))
}

private val ProPlan.titleRes: Int
    get() = when (productId) {
        ProProductId.YEARLY -> R.string.paywall_plan_yearly
        ProProductId.MONTHLY -> R.string.paywall_plan_monthly
        else -> R.string.paywall_plan_lifetime
    }

@Composable
private fun currentLocale() = LocalConfiguration.current.locales[0]
