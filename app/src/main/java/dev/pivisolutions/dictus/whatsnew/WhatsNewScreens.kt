package dev.pivisolutions.dictus.whatsnew

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.releasenotes.ReleaseNotes
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.ui.DictusLogo
import dev.pivisolutions.dictus.ui.boundedSheetMaxWidth
import dev.pivisolutions.dictus.ui.onboarding.OnboardingMetrics
import dev.pivisolutions.dictus.ui.onboarding.OnboardingPrimaryButton
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * Half the window's height under which the sheet is laid out compact, as iOS under 420 pt: the
 * logo beside the title and the text a size smaller, so the three highlights fit above Continuer
 * without dragging. Higher than iOS's: the Material drag handle and the navigation bar take more
 * of the sheet.
 */
private val CompactHalfHeight = 500.dp

/** Window height under which there is no half-height stop, as iOS in landscape. */
private val MinHeightForHalfSheet = 480.dp

/**
 * What's new after an update (#442): a sheet over the tabs with the Dictus logo, the version's
 * title, its highlights (at most three) and Continuer. It opens at half height; dragged to full
 * height it adds every change. Who sees it, and when, is `WhatsNew` in :core; the words are
 * `ReleaseNotes/<version>/<locale>.txt`. Port of iOS `WhatsNewView` (dictus-ios develop 63e2b59a,
 * DictusApp/Onboarding/WhatsNewView.swift:15-102), drawn with the app's own sheet, logo and
 * primary button.
 *
 * WHY A SHEET AND THREE LINES (Pierre's iOS device test, validated by Titus on 2026-11-19): a
 * full screen of rows read as a wall. Half a screen with the app behind it is what an update
 * deserves; dragging up reveals the full list.
 *
 * @param onShown the sheet is on screen with the app in front: record it as seen.
 * @param onFinish Continuer, or the sheet dragged down.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhatsNewSheet(notes: ReleaseNotes, onShown: () -> Unit, onFinish: () -> Unit) {
    // Recorded once the app is really in front (iOS `recordSeenIfOnScreen`), so a sheet composed
    // while the activity is still starting is not counted before the user can see it.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(notes) {
        lifecycle.currentStateFlow.first { it.isAtLeast(Lifecycle.State.RESUMED) }
        onShown()
    }
    val windowHeight = LocalConfiguration.current.screenHeightDp.dp
    val opensFull = windowHeight < MinHeightForHalfSheet
    // Turning the phone recreates the activity, and restoring a half-height sheet where there is
    // only the full height throws: the key keeps the two saved states apart.
    val sheetState = key(opensFull) { rememberModalBottomSheetState(skipPartiallyExpanded = opensFull) }
    var sheetHeight by remember { mutableIntStateOf(0) }
    ModalBottomSheet(
        onDismissRequest = onFinish,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        sheetMaxWidth = boundedSheetMaxWidth(),
        // No insets inside the sheet: it stops under the status bar, and the bottom one is
        // Continuer's own, so nothing shows under the button at half height.
        contentWindowInsets = { WindowInsets(0) },
        modifier = Modifier
            .statusBarsPadding()
            .onSizeChanged { sheetHeight = it.height }
            .testTag("whatsNew.notes"),
    ) {
        WhatsNewContent(
            notes = notes,
            showsAllChanges = opensFull || sheetState.targetValue == SheetValue.Expanded,
            isCompact = windowHeight / 2 < CompactHalfHeight,
            onFinish = onFinish,
            // The sheet is always full height and slides: at half height its bottom half is under
            // the screen's edge. Continuer goes up by as much, and no further while the sheet closes.
            buttonLift = {
                if (opensFull) 0 else sheetState.requireOffset().roundToInt().coerceIn(0, sheetHeight / 2)
            },
        )
    }
}

/**
 * The sheet's content, filling its height: the notes scroll, Continuer stays at the bottom.
 *
 * @param buttonLift how far above the sheet's bottom edge Continuer is drawn, in pixels.
 */
@Composable
internal fun WhatsNewContent(
    notes: ReleaseNotes,
    showsAllChanges: Boolean,
    isCompact: Boolean,
    onFinish: () -> Unit,
    buttonLift: () -> Int = { 0 },
) {
    val horizontalPadding = if (isCompact) 24.dp else 28.dp
    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = horizontalPadding)
                .padding(bottom = 16.dp),
        ) {
            ReleaseNotesHeader(title = notes.title, isCompact = isCompact)
            Spacer(Modifier.height(if (isCompact) 14.dp else 22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(if (isCompact) 10.dp else 18.dp)) {
                notes.highlights.forEach { ReleaseNoteRow(it, isCompact) }
                if (showsAllChanges) {
                    Text(
                        text = stringResource(R.string.whats_new_more),
                        color = MaterialTheme.colorScheme.onSurface,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .padding(top = 8.dp)
                            .semantics { heading() },
                    )
                    notes.changes.forEach { ReleaseNoteRow(it) }
                }
            }
        }
        Box(
            modifier = Modifier
                .offset { IntOffset(x = 0, y = -buttonLift()) }
                .background(MaterialTheme.colorScheme.surface)
                .navigationBarsPadding()
                .padding(horizontal = OnboardingMetrics.horizontalPadding)
                .padding(top = 8.dp, bottom = OnboardingMetrics.buttonBottomPadding),
        ) {
            OnboardingPrimaryButton(
                text = stringResource(R.string.whats_new_continue),
                onClick = onFinish,
                modifier = Modifier.testTag("whatsNew.continue"),
            )
        }
    }
}

/**
 * Réglages › À propos › Nouveautés: the logo, the title and every change of the running version,
 * the list the store gets (iOS `ReleaseNotesListView`, WhatsNewView.swift:85-107).
 */
@Composable
fun ReleaseNotesScreen(notes: ReleaseNotes, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("whatsNew.allChanges"),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.whats_new_back_cd),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp)
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(modifier = Modifier.widthIn(max = 560.dp)) {
                ReleaseNotesHeader(title = notes.title)
                Spacer(Modifier.height(26.dp))
                Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    notes.changes.forEach { ReleaseNoteRow(it) }
                }
            }
        }
    }
}

/** The Dictus logo over the version's title, centred; beside it in a compact sheet. */
@Composable
private fun ReleaseNotesHeader(title: String, isCompact: Boolean = false) {
    // Side bars white on the dark theme, grey on the light one, as on Home.
    val isDark = MaterialTheme.colorScheme.background == DictusColors.Background
    val logo = @Composable {
        DictusLogo(
            height = if (isCompact) 24.dp else 34.dp,
            sideBarColor = if (isDark) Color.White else Color(0xFF8E8E93),
        )
    }
    val titleText = @Composable {
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = if (isCompact) 22.sp else 26.sp,
            lineHeight = if (isCompact) 28.sp else 32.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
    }
    if (isCompact) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            logo()
            titleText()
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            logo()
            titleText()
        }
    }
}

/** One change: a bold title, one sentence under it, read by TalkBack as one item. */
@Composable
private fun ReleaseNoteRow(item: ReleaseNotes.Item, isCompact: Boolean = false) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(if (isCompact) 1.dp else 3.dp),
    ) {
        Text(
            text = item.title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = if (isCompact) 16.sp else 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = item.text,
            color = LocalDictusColors.current.textSecondary,
            fontSize = if (isCompact) 14.sp else 15.sp,
            lineHeight = if (isCompact) 18.sp else 20.sp,
        )
    }
}
