package dev.pivisolutions.dictus.history

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.semantics.Role
import dev.pivisolutions.dictus.ui.settings.DictusToggle
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Velocity
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.compose.runtime.collectAsState
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.core.ui.GlassCard
import dev.pivisolutions.dictus.core.vocabulary.VocabularyEntry
import dev.pivisolutions.dictus.vocabulary.VocabularyEditorSheet
import dev.pivisolutions.dictus.vocabulary.VocabularyEditorSubject
import dev.pivisolutions.dictus.vocabulary.VocabularyViewModel
import dev.pivisolutions.dictus.voicenotes.VoiceNoteResultScreen
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

@Composable
fun HistoryRoute(
    onBack: () -> Unit,
    historySwitch: Boolean? = null,
    onHistorySwitchChange: (Boolean) -> Unit = {},
    openVoiceNoteId: String? = null,
    viewModel: HistoryViewModel = hiltViewModel(),
    vocabularyViewModel: VocabularyViewModel = hiltViewModel(),
) {
    // The keyboard's « Ouvrir dans Dictus » (#428): the note's result card, once.
    LaunchedEffect(openVoiceNoteId) { openVoiceNoteId?.let(viewModel::openVoiceNote) }
    val state by viewModel.uiState.collectAsState()
    val vocabularyEntries by vocabularyViewModel.entries.collectAsState()
    val isVocabularyAvailable by vocabularyViewModel.isAvailable.collectAsState()
    val historyActions = rememberHistoryActions()
    HistoryScreen(
        state = state,
        onBack = onBack,
        onRequestDelete = viewModel::requestDelete,
        onCancelDelete = viewModel::cancelDelete,
        onConfirmDelete = viewModel::confirmDelete,
        onRequestClear = viewModel::requestClear,
        onCancelClear = viewModel::cancelClear,
        onConfirmClear = viewModel::confirmClear,
        onOpenDetail = viewModel::openDetail,
        onCloseDetail = viewModel::closeDetail,
        onCopy = historyActions::copy,
        onShare = historyActions::share,
        onFailureShown = viewModel::consumeFailure,
        historySwitch = historySwitch,
        onHistorySwitchChange = onHistorySwitchChange,
        vocabulary = HistoryVocabulary(vocabularyEntries, isVocabularyAvailable, vocabularyViewModel::save),
    )
}

/**
 * What the detail needs from the vocabulary for « Ajouter au vocabulaire » (#210): the stored
 * terms for the sheet's duplicate and merge checks, the gate, and the sheet's save.
 */
data class HistoryVocabulary(
    val entries: List<VocabularyEntry> = emptyList(),
    val isAvailable: Boolean = false,
    val save: (entry: VocabularyEntry, isNew: Boolean, onResult: (Boolean) -> Unit) -> Unit = { _, _, _ -> },
)

@Composable
fun HistoryScreen(
    state: HistoryUiState,
    onBack: () -> Unit,
    onRequestDelete: (Long) -> Unit,
    onCancelDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    onRequestClear: () -> Unit = {},
    onCancelClear: () -> Unit = {},
    onConfirmClear: () -> Unit = {},
    onOpenDetail: (Long) -> Unit = {},
    onCloseDetail: () -> Unit = {},
    onCopy: (String) -> Unit = {},
    onShare: (String) -> Unit = {},
    onFailureShown: () -> Unit = {},
    historySwitch: Boolean? = null,
    onHistorySwitchChange: (Boolean) -> Unit = {},
    vocabulary: HistoryVocabulary = HistoryVocabulary(),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    // Screen-local like iOS HistoryView's `@State query`; saveable so it survives the detail screen.
    var query by rememberSaveable { mutableStateOf("") }
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val currentOnBack by rememberUpdatedState(onBack)
    val pullThresholdPx = with(LocalDensity.current) { 96.dp.toPx() }
    val pullToBackConnection = remember(listState, pullThresholdPx) {
        object : NestedScrollConnection {
            private var downwardPull = 0f
            private var backTriggered = false

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (source == NestedScrollSource.UserInput &&
                    !listState.canScrollBackward &&
                    available.y > 0f
                ) {
                    downwardPull += available.y
                    if (!backTriggered && downwardPull >= pullThresholdPx) {
                        backTriggered = true
                        currentOnBack()
                    }
                } else if (available.y < 0f || listState.canScrollBackward) {
                    resetPull()
                }
                // Observe only: the LazyColumn remains the sole consumer of vertical scrolling.
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                resetPull()
                return Velocity.Zero
            }

            private fun resetPull() {
                downwardPull = 0f
                backTriggered = false
            }
        }
    }
    val pullToBackGesture = Modifier.pointerInput(pullThresholdPx) {
        var downwardPull = 0f
        var backTriggered = false
        detectVerticalDragGestures(
            onDragStart = {
                downwardPull = 0f
                backTriggered = false
            },
            onVerticalDrag = { change, amount ->
                downwardPull = if (amount > 0f) downwardPull + amount else 0f
                if (!backTriggered && downwardPull >= pullThresholdPx) {
                    backTriggered = true
                    currentOnBack()
                }
                change.consume()
            },
            onDragEnd = {
                downwardPull = 0f
                backTriggered = false
            },
            onDragCancel = {
                downwardPull = 0f
                backTriggered = false
            },
        )
    }
    val failureMessage = state.failure?.let { stringResource(R.string.history_error) }
    val copiedMessage = stringResource(R.string.history_copied)
    LaunchedEffect(failureMessage) {
        if (failureMessage != null) {
            snackbarHostState.showSnackbar(failureMessage)
            if (state.failure == HistoryFailure.DELETE) onFailureShown()
        }
    }

    // Switched off from the hub (#202), the saved entries stay on screen, dimmed and locked,
    // under the switch: iOS `proFeatureContent(isAvailable:)`. Nothing is deleted.
    val isLocked = historySwitch == false
    val hasEntries = !state.isLoading && state.failure != HistoryFailure.LOAD && state.entries.isNotEmpty()
    val canEdit = hasEntries && !isLocked
    // A query left in place when the switch goes off would keep filtering a locked list (iOS).
    LaunchedEffect(isLocked) { if (isLocked) query = "" }
    val visibleEntries = remember(state.entries, query) { TranscriptionSearch.filter(state.entries, query) }

    val selectedEntry = state.selectedEntryId?.let { selectedId ->
        state.entries.firstOrNull { it.id == selectedId }
    }
    BackHandler(enabled = selectedEntry != null, onBack = onCloseDetail)
    if (selectedEntry != null && selectedEntry.source == TranscriptionSource.SHARED_FILE) {
        // A shared voice note opens on its transcript card, iOS `VoiceNoteResultView` (#429).
        VoiceNoteResultScreen(entry = selectedEntry, onBack = onCloseDetail)
        return
    }
    if (selectedEntry != null) {
        HistoryDetailScreen(
            entry = selectedEntry,
            onBack = onCloseDetail,
            onCopy = {
                onCopy(selectedEntry.text)
                coroutineScope.launch { snackbarHostState.showSnackbar(copiedMessage) }
            },
            onShare = { onShare(selectedEntry.text) },
            snackbarHostState = snackbarHostState,
            vocabulary = vocabulary,
        )
        return
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier.nestedScroll(pullToBackConnection),
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.history_back_cd))
                }
                Text(
                    stringResource(R.string.history_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                // Search and clear only make sense over a list that has something in it.
                if (canEdit) {
                    TextButton(onClick = onRequestClear, modifier = Modifier.testTag("history_clear")) {
                        Text(stringResource(R.string.history_clear), color = MaterialTheme.colorScheme.error)
                    }
                }
            }

            if (historySwitch != null) {
                HistorySwitchSection(isOn = historySwitch, onChange = onHistorySwitchChange)
            }

            if (canEdit) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .testTag("history_search"),
                    placeholder = { Text(stringResource(R.string.history_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                )
            }

            when {
                state.isLoading -> Box(
                    Modifier.fillMaxSize().then(pullToBackGesture).testTag("history_loading"),
                    contentAlignment = Alignment.Center,
                ) { CircularProgressIndicator() }
                state.failure == HistoryFailure.LOAD -> Box(
                    Modifier.fillMaxSize().then(pullToBackGesture).padding(32.dp).testTag("history_error"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.history_error),
                        color = LocalDictusColors.current.textSecondary,
                    )
                }
                state.entries.isEmpty() -> Box(
                    Modifier.fillMaxSize().then(pullToBackGesture).padding(32.dp).testTag("history_empty"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(R.string.history_empty),
                        color = LocalDictusColors.current.textSecondary,
                    )
                }
                visibleEntries.isEmpty() -> Column(
                    Modifier.fillMaxSize().then(pullToBackGesture).padding(32.dp).testTag("history_no_results"),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        stringResource(R.string.history_no_results_title),
                        color = MaterialTheme.colorScheme.onBackground,
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.history_no_results_body, query.trim()),
                        color = LocalDictusColors.current.textSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
                else -> LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (isLocked) Modifier.alpha(LockedAlpha).lockedContent() else Modifier)
                        .testTag("history_list"),
                    state = listState,
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(visibleEntries, key = { it.id }) { entry ->
                        HistoryCard(
                            entry = entry,
                            onOpen = { onOpenDetail(entry.id) },
                            onDelete = { onRequestDelete(entry.id) },
                        )
                    }
                }
            }
        }
    }

    if (state.pendingDeleteId != null) {
        AlertDialog(
            onDismissRequest = onCancelDelete,
            title = { Text(stringResource(R.string.history_delete_title)) },
            text = { Text(stringResource(R.string.history_delete_body)) },
            confirmButton = {
                TextButton(onClick = onConfirmDelete) { Text(stringResource(R.string.history_delete_confirm)) }
            },
            dismissButton = {
                TextButton(onClick = onCancelDelete) { Text(stringResource(R.string.history_delete_cancel)) }
            },
        )
    }

    if (state.isClearPending) {
        AlertDialog(
            onDismissRequest = onCancelClear,
            title = { Text(stringResource(R.string.history_clear_title)) },
            text = { Text(stringResource(R.string.history_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        query = ""
                        onConfirmClear()
                    },
                ) { Text(stringResource(R.string.history_clear_confirm), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = onCancelClear) { Text(stringResource(R.string.history_delete_cancel)) }
            },
        )
    }
}

@Composable
private fun HistoryCard(
    entry: TranscriptionHistoryEntry,
    onOpen: () -> Unit,
    onDelete: () -> Unit,
) {
    val locale = Locale.getDefault()
    val dateTime = remember(entry.createdAtEpochMillis, locale) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(entry.createdAtEpochMillis))
    }
    val language = when (entry.requestedLanguage.lowercase(Locale.ROOT)) {
        "auto" -> stringResource(R.string.history_language_automatic)
        "fr" -> Locale.FRENCH.getDisplayLanguage(locale)
        "en" -> Locale.ENGLISH.getDisplayLanguage(locale)
        "es" -> Locale("es").getDisplayLanguage(locale)
        "de" -> Locale.GERMAN.getDisplayLanguage(locale)
        else -> entry.requestedLanguage.uppercase(locale)
    }
    val seconds = (entry.durationMillis.coerceAtLeast(0L) / 1000.0).roundToInt()
    val duration = pluralStringResource(R.plurals.history_duration_seconds, seconds, seconds)

    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("history_card_${entry.id}"),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = entry.text,
                    maxLines = 2,
                    minLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 16.sp,
                )
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Marked as a shared file, not a dictation, iOS `HistoryRow` (#429).
                    if (entry.source == TranscriptionSource.SHARED_FILE) {
                        Icon(
                            Icons.Default.GraphicEq,
                            contentDescription = stringResource(R.string.voice_note_title),
                            tint = LocalDictusColors.current.textSecondary,
                            modifier = Modifier.size(16.dp).testTag("history_voice_note_${entry.id}"),
                        )
                        Spacer(Modifier.width(4.dp))
                    }
                    Text(
                        text = stringResource(R.string.history_metadata, dateTime, language, duration),
                        color = LocalDictusColors.current.textSecondary,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = stringResource(R.string.history_delete_cd),
                    tint = LocalDictusColors.current.textSecondary,
                )
            }
        }
    }
}

@Composable
private fun HistoryDetailScreen(
    entry: TranscriptionHistoryEntry,
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    snackbarHostState: SnackbarHostState,
    vocabulary: HistoryVocabulary,
) {
    val metadata = historyMetadata(entry)
    // The sheet started from a selection, null when closed. Opened here, over the transcript,
    // as iOS: the selected word is the context, and it is the sheet « Ajouter un terme » opens.
    var vocabularySubject by remember { mutableStateOf<VocabularyEditorSubject?>(null) }
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        modifier = Modifier.testTag("history_detail"),
        topBar = {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.history_back_cd))
                }
                Text(
                    stringResource(R.string.history_detail_title),
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                )
                IconButton(onClick = onCopy) {
                    Icon(Icons.Default.ContentCopy, stringResource(R.string.history_copy_cd))
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, stringResource(R.string.history_share_cd))
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    metadata,
                    color = LocalDictusColors.current.textSecondary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    TranscriptText(
                        text = entry.text,
                        style = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onBackground),
                        isVocabularyAvailable = vocabulary.isAvailable,
                        onAddToVocabulary = { vocabularySubject = VocabularyEditorSubject.Observed(it) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }

    vocabularySubject?.let { subject ->
        VocabularyEditorSheet(
            subject = subject,
            entries = vocabulary.entries,
            onSave = vocabulary.save,
            onDismiss = { vocabularySubject = null },
        )
    }
}

@Composable
private fun historyMetadata(entry: TranscriptionHistoryEntry): String {
    val locale = Locale.getDefault()
    val dateTime = remember(entry.createdAtEpochMillis, locale) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, locale)
            .format(Date(entry.createdAtEpochMillis))
    }
    val language = when (entry.requestedLanguage.lowercase(Locale.ROOT)) {
        "auto" -> stringResource(R.string.history_language_automatic)
        "fr" -> Locale.FRENCH.getDisplayLanguage(locale)
        "en" -> Locale.ENGLISH.getDisplayLanguage(locale)
        "es" -> Locale("es").getDisplayLanguage(locale)
        "de" -> Locale.GERMAN.getDisplayLanguage(locale)
        else -> entry.requestedLanguage.uppercase(locale)
    }
    val seconds = (entry.durationMillis.coerceAtLeast(0L) / 1000.0).roundToInt()
    val duration = pluralStringResource(R.plurals.history_duration_seconds, seconds, seconds)
    return stringResource(R.string.history_metadata, dateTime, language, duration)
}

/**
 * The History switch at the top of the screen the hub opens (#202), iOS `ProFeatureSwitchSection`
 * for `.history`: the switch, and while it is off, why the list is locked and that nothing was
 * deleted.
 */
@Composable
private fun HistorySwitchSection(isOn: Boolean, onChange: (Boolean) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surface)
                .toggleable(value = isOn, role = Role.Switch, onValueChange = onChange)
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("history_switch"),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.pro_feature_history),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 17.sp,
                modifier = Modifier.weight(1f),
            )
            DictusToggle(checked = isOn, onToggle = { onChange(!isOn) })
        }
        if (!isOn) {
            Text(
                text = stringResource(R.string.history_switch_off_footer),
                color = LocalDictusColors.current.textSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
            )
        }
    }
}

/** How far a switched-off history fades, iOS `ProFeatureDimming.opacity`. */
private const val LockedAlpha = 0.45f

/** Swallows every touch: a locked list is visible, never editable (iOS `allowsHitTesting(false)`). */
private fun Modifier.lockedContent(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
        }
    }
}
