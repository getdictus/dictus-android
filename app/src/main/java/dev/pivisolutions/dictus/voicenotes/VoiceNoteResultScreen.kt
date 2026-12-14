package dev.pivisolutions.dictus.voicenotes

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.core.ui.GlassCard
import dev.pivisolutions.dictus.history.TranscriptionHistoryEntry
import kotlin.math.roundToInt

/**
 * A voice note opened from the history (#429), iOS `VoiceNoteResultView`: the note's card, alone,
 * under the title « Message vocal ». Also where the keyboard's « Ouvrir dans Dictus » leads (#428).
 */
@Composable
fun VoiceNoteResultScreen(entry: TranscriptionHistoryEntry, onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .testTag("voice_note_result"),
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
                    contentDescription = stringResource(R.string.voice_notes_back_cd),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                text = stringResource(R.string.voice_note_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            CardHeader(entry.createdAtEpochMillis, entry.durationSeconds)
            Spacer(modifier = Modifier.height(8.dp))
            Transcript(entry.text)
        }
        Spacer(modifier = Modifier.height(32.dp))
    }
}

/** Rounded as the queue rounds a note's length, so a note reads the same before and after the history took it. */
internal val TranscriptionHistoryEntry.durationSeconds: Int get() = (durationMillis / 1000.0).roundToInt()

/** iOS metadata line: icon, date, duration. */
@Composable
private fun CardHeader(sharedAt: Long, durationSeconds: Int) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Default.GraphicEq,
            contentDescription = null,
            tint = LocalDictusColors.current.textSecondary,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = listOf(
                DateUtils.formatDateTime(
                    context,
                    sharedAt,
                    DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME,
                ),
                durationLabel(durationSeconds),
            ).joinToString(" · "),
            color = LocalDictusColors.current.textSecondary,
            fontSize = 13.sp,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun Transcript(text: String) {
    val context = LocalContext.current
    var copied by remember(text) { mutableStateOf(false) }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.voice_notes_transcript),
            color = LocalDictusColors.current.textSecondary,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
        TextButton(
            onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Dictus", text))
                copied = true
            },
            modifier = Modifier.testTag("voice_note_copy"),
        ) {
            Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(
                text = stringResource(if (copied) R.string.voice_notes_copied else R.string.voice_notes_copy),
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
    // Selectable, so a part of it can be copied too.
    SelectionContainer {
        Text(text = text, color = MaterialTheme.colorScheme.onBackground, fontSize = 16.sp)
    }
}

/** iOS `VoiceNote.durationLabel`: « 42s », « 3m 05s ». */
internal fun durationLabel(seconds: Int): String =
    if (seconds < 60) "${maxOf(0, seconds)}s" else "%dm %02ds".format(seconds / 60, seconds % 60)
