package dev.pivisolutions.dictus.home

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.core.ui.GlassCard
import dev.pivisolutions.dictus.core.voicenotes.VoiceNote
import dev.pivisolutions.dictus.voicenotes.durationLabel
import java.util.UUID

/** The card with the app's own queue behind it. */
@Composable
fun FailedVoiceNotesCard(viewModel: FailedVoiceNotesViewModel = hiltViewModel()) {
    val notes by viewModel.notes.collectAsState()
    val canRetry by viewModel.canRetry.collectAsState()
    FailedVoiceNotesCard(notes, canRetry, onRetry = viewModel::retry, onDelete = viewModel::delete)
}

/**
 * One row per voice note that failed and whose audio is kept: try again, or delete (#598). Port of
 * iOS `FailedRecordingsCard`, which does it for dictations. Draws nothing, its space included, when
 * there is none.
 *
 * WHY on Home and not in the history: the history stores text, and a failed note has none.
 */
@Composable
fun FailedVoiceNotesCard(
    notes: List<VoiceNote>,
    canRetry: Boolean,
    onRetry: (VoiceNote) -> Unit,
    onDelete: (UUID) -> Unit,
) {
    if (notes.isEmpty()) return
    var toDelete by rememberSaveable { mutableStateOf<String?>(null) }

    Spacer(modifier = Modifier.height(16.dp))
    GlassCard(modifier = Modifier.fillMaxWidth().testTag("home_failed_voice_notes")) {
        Text(
            text = stringResource(R.string.home_failed_voice_notes_title),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 17.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Spacer(modifier = Modifier.height(4.dp))
        notes.forEach { note ->
            FailedVoiceNoteRow(note, canRetry, onRetry = { onRetry(note) }, onDelete = { toDelete = note.id.toString() })
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.home_failed_voice_notes_caption),
            color = LocalDictusColors.current.textSecondary,
            fontSize = 13.sp,
        )
    }

    // Looked up again: the note can go while the question is on screen (its 7 days, a clear).
    val asked = notes.firstOrNull { it.id.toString() == toDelete } ?: return
    AlertDialog(
        onDismissRequest = { toDelete = null },
        title = { Text(stringResource(R.string.home_failed_voice_notes_delete_title)) },
        confirmButton = {
            TextButton(
                onClick = {
                    toDelete = null
                    onDelete(asked.id)
                },
            ) { Text(stringResource(R.string.home_failed_voice_notes_delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = {
            TextButton(onClick = { toDelete = null }) { Text(stringResource(R.string.history_delete_cancel)) }
        },
    )
}

@Composable
private fun FailedVoiceNoteRow(note: VoiceNote, canRetry: Boolean, onRetry: () -> Unit, onDelete: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(modifier = Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
            Text(
                text = DateUtils.formatDateTime(
                    LocalContext.current,
                    note.receivedAt,
                    DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY or DateUtils.FORMAT_SHOW_DATE or
                        DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME,
                ),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 13.sp,
            )
            note.durationSeconds?.let {
                Text(text = durationLabel(it), color = LocalDictusColors.current.textSecondary, fontSize = 13.sp)
            }
        }
        if (canRetry) {
            TextButton(onClick = onRetry, modifier = Modifier.testTag("home_failed_voice_note_retry")) {
                Text(
                    text = stringResource(R.string.home_failed_voice_notes_retry),
                    color = DictusColors.Accent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
        IconButton(onClick = onDelete, modifier = Modifier.testTag("home_failed_voice_note_delete")) {
            Icon(
                imageVector = Icons.Outlined.Delete,
                contentDescription = stringResource(R.string.home_failed_voice_notes_delete),
                tint = LocalDictusColors.current.textSecondary,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
