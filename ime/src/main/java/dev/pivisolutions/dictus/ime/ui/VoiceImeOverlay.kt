package dev.pivisolutions.dictus.ime.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.pivisolutions.dictus.core.R as CoreR
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.ime.R
import dev.pivisolutions.dictus.ime.haptics.HapticHelper
import dev.pivisolutions.dictus.ime.voice.VoiceImeMessageReason
import dev.pivisolutions.dictus.ime.voice.VoiceImeUiState

/**
 * Dictation-only overlay rendered by [dev.pivisolutions.dictus.ime.DictusVoiceImeService] (#572).
 *
 * Reuses [RecordingScreen] and [TranscribingScreen] directly (no duplicated waveform/recording UI)
 * and renders a same-height status panel with a "Back to keyboard" action whenever recording cannot
 * start or transcription yields no words.
 */
@Composable
fun VoiceImeOverlay(
    uiState: VoiceImeUiState,
    onCancel: () -> Unit,
    onConfirm: () -> Unit,
    onBackToKeyboard: () -> Unit,
    onRetry: () -> Unit,
    onOpenDictusForMic: () -> Unit,
    onOpenDictusForModels: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (uiState) {
        VoiceImeUiState.Starting -> {
            RecordingScreen(
                elapsedMs = 0L,
                energy = emptyList(),
                onCancel = onCancel,
                onConfirm = {},
                onSwitchKeyboard = onBackToKeyboard,
                onMicTap = {},
                modifier = modifier,
            )
        }
        is VoiceImeUiState.Recording -> {
            RecordingScreen(
                elapsedMs = uiState.elapsedMs,
                energy = uiState.energy,
                onCancel = onCancel,
                onConfirm = onConfirm,
                onSwitchKeyboard = onBackToKeyboard,
                onMicTap = {},
                modifier = modifier,
            )
        }
        VoiceImeUiState.Transcribing -> {
            TranscribingScreen(modifier = modifier)
        }
        is VoiceImeUiState.Message -> {
            VoiceImeMessagePanel(
                reason = uiState.reason,
                onBackToKeyboard = onBackToKeyboard,
                onRetry = onRetry,
                onOpenDictusForMic = onOpenDictusForMic,
                onOpenDictusForModels = onOpenDictusForModels,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun VoiceImeMessagePanel(
    reason: VoiceImeMessageReason,
    onBackToKeyboard: () -> Unit,
    onRetry: () -> Unit,
    onOpenDictusForMic: () -> Unit,
    onOpenDictusForModels: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val title = when (reason) {
        VoiceImeMessageReason.MICROPHONE_MISSING -> stringResource(R.string.ime_mic_refused_notice)
        VoiceImeMessageReason.MODEL_MISSING -> stringResource(CoreR.string.model_missing_title)
        VoiceImeMessageReason.DICTATION_IN_PROGRESS -> stringResource(R.string.ime_app_dictation_in_progress)
        VoiceImeMessageReason.CALL_HOLDS_MICROPHONE -> stringResource(CoreR.string.dictation_call_holds_microphone)
        VoiceImeMessageReason.START_FAILED -> stringResource(R.string.ime_voice_start_failed)
        VoiceImeMessageReason.NO_WORDS_DETECTED -> stringResource(CoreR.string.dictation_no_words_detected)
        VoiceImeMessageReason.TRANSCRIPTION_FAILED -> stringResource(R.string.ime_voice_dictation_failed)
    }
    val subtitle = when (reason) {
        VoiceImeMessageReason.MODEL_MISSING -> stringResource(CoreR.string.model_missing_body)
        else -> null
    }
    val primaryAction: Pair<String, () -> Unit>? = when (reason) {
        VoiceImeMessageReason.MICROPHONE_MISSING -> stringResource(R.string.ime_mic_refused_action) to onOpenDictusForMic
        VoiceImeMessageReason.MODEL_MISSING -> stringResource(R.string.ime_mic_refused_action) to onOpenDictusForModels
        VoiceImeMessageReason.START_FAILED,
        VoiceImeMessageReason.NO_WORDS_DETECTED,
        VoiceImeMessageReason.TRANSCRIPTION_FAILED,
        -> stringResource(CoreR.string.model_loading_retry) to onRetry
        VoiceImeMessageReason.DICTATION_IN_PROGRESS,
        VoiceImeMessageReason.CALL_HOLDS_MICROPHONE,
        -> null
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(LocalKeyboardSizing.current.totalHeight)
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = title,
            color = LocalDictusColors.current.keyText,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 3,
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = subtitle,
                color = LocalDictusColors.current.keyText.copy(alpha = 0.7f),
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (primaryAction != null) {
                VoiceImeActionPill(
                    label = primaryAction.first,
                    containerColor = DictusColors.Accent,
                    contentColor = Color.White,
                    onClick = {
                        HapticHelper.performKeyHaptic(view)
                        primaryAction.second()
                    },
                )
            }
            VoiceImeActionPill(
                label = stringResource(R.string.ime_voice_back_to_keyboard),
                containerColor = null,
                contentColor = LocalDictusColors.current.keyText,
                onClick = {
                    HapticHelper.performKeyHaptic(view)
                    onBackToKeyboard()
                },
            )
        }
    }
}

@Composable
private fun VoiceImeActionPill(
    label: String,
    containerColor: Color?,
    contentColor: Color,
    onClick: () -> Unit,
) {
    val backgroundModifier = if (containerColor != null) {
        Modifier.background(containerColor, CircleShape)
    } else {
        Modifier.keyboardGlass(CircleShape)
    }
    Box(
        modifier = Modifier
            .height(40.dp)
            .clip(CircleShape)
            .then(backgroundModifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}
