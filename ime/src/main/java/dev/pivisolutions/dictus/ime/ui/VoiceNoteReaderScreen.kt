package dev.pivisolutions.dictus.ime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNote
import dev.pivisolutions.dictus.ime.R
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The shared voice note reader (#428), iOS `VoiceNoteReaderView`: it takes the whole keyboard, the
 * bar's 52dp included, as the recording screen does, and never changes the keyboard's height.
 *
 * ```
 * [ ✕ ]            1:42  FR             [ 🗑 ]
 *                   ● ○ ○
 *   Salut, je voulais te dire que pour samedi
 *   c'est bon de mon côté…              ← swipe
 *   (↗)  [=============  Insérer  =============]
 * ```
 *
 * The ✕ sits at ☰'s place and size, 🗑 at the mic pill's. Pages move horizontally, newest first;
 * a long text scrolls vertically within its page. With no page left (the last one deleted) it shows
 * the empty state.
 *
 * @param onOpenInDictus null hides « Ouvrir dans Dictus » for a note the history did not take: the
 *   app has no screen to open it on since « Messages vocaux » went (an Android difference).
 */
@Composable
fun VoiceNoteReaderScreen(
    pages: List<KeyboardVoiceNote>,
    onClose: () -> Unit,
    onInsert: (String) -> Unit,
    onOpenInDictus: (String) -> Unit,
    onDelete: (String) -> Unit,
    onPageShown: (String) -> Unit,
) {
    val pagerState = rememberPagerState { pages.size }
    val visible = pages.getOrNull(pagerState.currentPage.coerceAtMost(pages.lastIndex))
    val pageShown by rememberUpdatedState(onPageShown)
    val currentPages by rememberUpdatedState(pages)
    // A swipe, or a delete that brought another page forward, is a use of the page now on screen.
    // The first page's use is recorded by the reader when it opens.
    LaunchedEffect(pagerState) {
        snapshotFlow { currentPages.getOrNull(pagerState.currentPage)?.id }
            .distinctUntilChanged()
            .collect { id -> id?.let(pageShown) }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(TOOLBAR_HEIGHT + LocalKeyboardSizing.current.keyAreaHeight)
            .background(MaterialTheme.colorScheme.background)
            .testTag("voice_note_reader"),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(TOOLBAR_HEIGHT)
                .padding(start = 8.dp, end = 8.dp, top = 4.dp),
        ) {
            PanelBarIcon(
                iconRes = R.drawable.ic_close,
                description = stringResource(R.string.ime_voice_note_close),
                width = 56.dp,
                onClick = onClose,
                modifier = Modifier.align(Alignment.CenterStart),
            )
            if (visible != null) {
                PageFacts(visible, pageCount = pages.size, current = pagerState.currentPage, modifier = Modifier.align(Alignment.Center))
                PanelBarIcon(
                    iconRes = R.drawable.ic_delete,
                    description = stringResource(R.string.ime_voice_note_delete),
                    width = 56.dp,
                    onClick = { onDelete(visible.id) },
                    // iOS: red, because it removes something.
                    tint = DictusColors.Recording,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .padding(end = MIC_HALO_OUTSET),
                )
            }
        }
        if (visible == null) {
            EmptyState(Modifier.weight(1f))
        } else {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                key = { pages[it].id },
            ) { index ->
                Text(
                    text = pages[index].transcript,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 17.sp,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("voice_note_reader_text"),
                )
            }
            ActionRow(
                onOpenInDictus = if (visible.inHistory) ({ onOpenInDictus(visible.id) }) else null,
                onInsert = { onInsert(visible.id) },
            )
        }
    }
}

/** Duration and language on one line, the page dots under them when there is more than one note. */
@Composable
private fun PageFacts(page: KeyboardVoiceNote, pageCount: Int, current: Int, modifier: Modifier) {
    val secondary = LocalDictusColors.current.textSecondary
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            page.durationLabel?.let { Text(it, color = secondary, fontSize = 13.sp, fontWeight = FontWeight.Medium) }
            page.languageBadge?.let {
                Text(
                    text = it,
                    color = secondary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onBackground.copy(alpha = 0.1f))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        if (pageCount > 1) {
            Row(modifier = Modifier.clearAndSetSemantics {}, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                repeat(pageCount) { index ->
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(
                                if (index == current) DictusColors.Accent else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.25f),
                            ),
                    )
                }
            }
        }
    }
}

/** « Ouvrir dans Dictus » as a round glass button, « Insérer » taking the rest of the width. */
@Composable
private fun ActionRow(onOpenInDictus: (() -> Unit)?, onInsert: () -> Unit) {
    val view = LocalView.current
    val insertLabel = stringResource(R.string.ime_voice_note_insert)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (onOpenInDictus != null) {
            val openLabel = stringResource(R.string.ime_voice_note_open_in_dictus)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .keyboardGlass(CircleShape)
                    .clickable {
                        HapticHelper.performKeyHaptic(view)
                        onOpenInDictus()
                    }
                    .clearAndSetSemantics {
                        contentDescription = openLabel
                        role = Role.Button
                        onClick { onOpenInDictus(); true }
                    }
                    .testTag("voice_note_reader_open"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_open_in_app),
                    contentDescription = null,
                    tint = keyboardGlass().iconSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .height(44.dp)
                .clip(CircleShape)
                .background(DictusColors.Accent)
                .clickable {
                    HapticHelper.performInsertHaptic(view)
                    onInsert()
                }
                .testTag("voice_note_reader_insert"),
            contentAlignment = Alignment.Center,
        ) {
            Text(insertLabel, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** The last page deleted: what the feature is and how to feed it. */
@Composable
private fun EmptyState(modifier: Modifier) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 32.dp, end = 32.dp, bottom = 24.dp)
            .testTag("voice_note_reader_empty"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
    ) {
        Text(
            text = stringResource(R.string.ime_voice_note_empty_title),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = stringResource(R.string.ime_voice_note_empty_body),
            color = LocalDictusColors.current.textSecondary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}
