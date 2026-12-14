package dev.pivisolutions.dictus.whatsnew

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.flow.first

/**
 * What's new after an update (#442): a sheet over the tabs with the Dictus logo, the version's
 * title, its highlights (at most three) and Continuer. Who sees it, and when, is `WhatsNew` in
 * :core; the words are `ReleaseNotes/<version>/<locale>.txt`. Design of iOS `WhatsNewView`
 * (dictus-ios develop d526f3bf, DictusApp/Onboarding/WhatsNewView.swift:15-63), drawn with the
 * app's own sheet, logo and primary button.
 *
 * WHY A SHEET AND THREE LINES (Pierre's iOS device test, validated by Titus on 2026-11-19): a
 * full screen of rows read as a wall. A short sheet with the app behind it is what an update
 * deserves; the full list stays one tap away in Réglages.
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
    ModalBottomSheet(
        onDismissRequest = onFinish,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        sheetMaxWidth = boundedSheetMaxWidth(),
        modifier = Modifier.testTag("whatsNew.notes"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 28.dp)
                .padding(top = 8.dp),
        ) {
            ReleaseNotesHeader(title = notes.title)
            Spacer(Modifier.height(22.dp))
            Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                notes.highlights.forEach { ReleaseNoteRow(it) }
            }
            Spacer(Modifier.height(28.dp))
            OnboardingPrimaryButton(
                text = stringResource(R.string.whats_new_continue),
                onClick = onFinish,
                modifier = Modifier.testTag("whatsNew.continue"),
            )
            Spacer(Modifier.height(OnboardingMetrics.buttonBottomPadding + 8.dp))
            Spacer(Modifier.navigationBarsPadding())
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

/** The Dictus logo over the version's title, centred. */
@Composable
private fun ReleaseNotesHeader(title: String) {
    // Side bars white on the dark theme, grey on the light one, as on Home.
    val isDark = MaterialTheme.colorScheme.background == DictusColors.Background
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DictusLogo(height = 34.dp, sideBarColor = if (isDark) Color.White else Color(0xFF8E8E93))
        Spacer(Modifier.height(14.dp))
        Text(
            text = title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 26.sp,
            lineHeight = 32.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
    }
}

/** One change: a bold title, one sentence under it, read by TalkBack as one item. */
@Composable
private fun ReleaseNoteRow(item: ReleaseNotes.Item) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = item.title,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = item.text,
            color = LocalDictusColors.current.textSecondary,
            fontSize = 15.sp,
            lineHeight = 20.sp,
        )
    }
}
