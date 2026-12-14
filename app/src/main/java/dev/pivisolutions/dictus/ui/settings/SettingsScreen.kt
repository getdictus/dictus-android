package dev.pivisolutions.dictus.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.activity.compose.BackHandler
import java.text.NumberFormat
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import dev.pivisolutions.dictus.BuildConfig
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.logging.TimberSetup
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import androidx.compose.material3.MaterialTheme

/**
 * Settings tab, laid out like the iOS `SettingsView`: a large « Réglages » title, then the
 * Transcription, Clavier, Apparence and À propos sections in sentence case.
 *
 * Uses [SettingsViewModel] (Hilt-injected) for all DataStore reads and writes.
 * Each section's rows are grouped inside a [SettingsCard] with rounded corners and
 * Surface background, matching the iOS design's grouped settings style.
 *
 * Choices are inline, as on iOS: toggles use [DictusToggle], pickers open a dropdown
 * menu anchored to their row (iOS `.menu` pickers), the default keyboard mode is a
 * segmented control (iOS `DefaultLayerPicker`). Only rows iOS pushes as a screen
 * (Sounds, Licences, Debug Logs) navigate away. Apparence has no iOS equivalent
 * (iOS follows the system) and sits between Clavier and À propos.
 *
 * [onClose] is set only when the keyboard opened this screen (#416): the screen is then the
 * whole task, with no bottom navigation (#86), so a back arrow and the system back gesture
 * leave it for the app the user was typing in. iOS gets the same exit from the system's
 * « ◀ app » link in the status bar.
 *
 * WHY hiltViewModel() here (not parameter injection): The ViewModel is scoped to
 * this composable's lifecycle. Passing it as a parameter would require the caller
 * (AppNavHost) to know about settings internals — poor encapsulation.
 */
@Composable
fun SettingsScreen(
    viewModel: SettingsViewModel = hiltViewModel(),
    onNavigateToLicences: () -> Unit = {},
    onNavigateToDebugLogs: () -> Unit = {},
    onNavigateToSoundSettings: () -> Unit = {},
    onNavigateToTranscriptionDebug: () -> Unit = {},
    onNavigateToFeedback: () -> Unit = {},
    whatsNewRowVisible: Boolean = false,
    onNavigateToWhatsNew: () -> Unit = {},
    onClose: (() -> Unit)? = null,
    proRowVisible: Boolean = false,
    isPro: Boolean = false,
    onNavigateToProHub: () -> Unit = {},
    clearHistoryVisible: Boolean = false,
    clearHistoryEnabled: Boolean = false,
    historyCount: Int = 0,
    onClearHistory: () -> Unit = {},
) {
    val language by viewModel.language.collectAsState()
    val activeModel by viewModel.activeModel.collectAsState()
    val keyboardLanguage by viewModel.keyboardLanguage.collectAsState()
    val activeLanguagesVisible by viewModel.activeLanguagesVisible.collectAsState()
    val activeLanguageOptions by viewModel.activeLanguageOptions.collectAsState()
    val suggestionsEnabled by viewModel.suggestionsEnabled.collectAsState()
    val autocorrectEnabled by viewModel.autocorrectEnabled.collectAsState()
    val pasteOfferEnabled by viewModel.pasteOfferEnabled.collectAsState()
    val keepAutocorrectMidFieldEnabled by viewModel.keepAutocorrectMidFieldEnabled.collectAsState()
    val textReplacementsEnabled by viewModel.textReplacementsEnabled.collectAsState()
    val numberRowSettingVisible by viewModel.numberRowSettingVisible.collectAsState()
    val numberRowEnabled by viewModel.numberRowEnabled.collectAsState()
    val swipeSettingVisible by viewModel.swipeSettingVisible.collectAsState()
    val swipeTypingEnabled by viewModel.swipeTypingEnabled.collectAsState()
    val swipeTrailEnabled by viewModel.swipeTrailEnabled.collectAsState()
    val bilingualRow by viewModel.bilingualRow.collectAsState()
    val hapticsEnabled by viewModel.hapticsEnabled.collectAsState()
    val silenceAutoStopEnabled by viewModel.silenceAutoStopEnabled.collectAsState()
    val keySoundsEnabled by viewModel.keySoundsEnabled.collectAsState()
    val learnedWordCount by viewModel.learnedWordCount.collectAsState()
    val theme by viewModel.theme.collectAsState()
    val uiLanguage by viewModel.uiLanguage.collectAsState()
    val debugProForced by viewModel.debugProEntitlementForced.collectAsState()

    val context = LocalContext.current

    var showResetLearnedWords by remember { mutableStateOf(false) }
    var showClearHistory by remember { mutableStateOf(false) }
    var showActiveLanguages by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
    ) {
        if (onClose != null) {
            BackHandler(onBack = onClose)
            IconButton(onClick = onClose, modifier = Modifier.padding(start = 4.dp, top = 8.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.settings_close_cd),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
        }
        // iOS `.navigationTitle("Settings")`, shown as a large title.
        Text(
            text = stringResource(R.string.nav_settings),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 34.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .padding(start = 16.dp, top = if (onClose != null) 8.dp else 24.dp, end = 16.dp)
                .semantics { heading() },
        )

        // ---------- SECTION: Dictus Pro (#207) ----------
        // iOS SettingsView section 0, first and on its own: shown while Pro is on sale, or in
        // a Debug build under the forced entitlement (`ProViewModel.State.settingsRowVisible`).
        if (proRowVisible) {
            Spacer(modifier = Modifier.height(24.dp))
            SettingsCard {
                SettingRow(
                    label = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.WorkspacePremium,
                                contentDescription = null,
                                tint = DictusColors.Accent,
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            SettingLabel(stringResource(R.string.pro_title))
                        }
                    },
                    modifier = Modifier
                        .clickable(onClick = onNavigateToProHub)
                        .testTag("settings_pro_row"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (isPro) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = stringResource(R.string.pro_settings_active_cd),
                                tint = DictusColors.Success,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        SettingChevron()
                    }
                }
            }
        }

        // ---------- SECTION: Transcription ----------
        SectionHeader(text = stringResource(R.string.settings_section_transcription))
        SettingsCard {
            SettingMenuRow(
                label = stringResource(R.string.settings_language),
                options = listOf(
                    "follow" to stringResource(R.string.settings_language_follow_keyboard),
                    "auto" to stringResource(R.string.settings_language_auto),
                    "fr" to stringResource(R.string.settings_language_fr),
                    "en" to stringResource(R.string.settings_language_en),
                    "es" to stringResource(R.string.settings_language_es),
                    "de" to stringResource(R.string.settings_language_de),
                ),
                selected = language,
                onSelect = { viewModel.setLanguage(it) },
            )
            // Android addition decided by Pierre (#485): iOS has no silence auto-stop.
            SettingDivider()
            SettingToggleRow(
                label = stringResource(R.string.settings_silence_auto_stop),
                checked = silenceAutoStopEnabled,
                onToggle = { viewModel.toggleSilenceAutoStop() },
                modifier = Modifier.testTag("settings.transcription.silenceAutoStop"),
            )
            // iOS SettingsView, last row of Transcription (#202): for a user entitled to the
            // history, and for anyone who still has something to delete, saved transcriptions or
            // the debug log, Pro or not (`HistoryAvailability.clearRowIsVisible`, iOS #906). The
            // count is a trailing detail, never inside the sentence, and never « 0 » on a row
            // that still empties the debug log.
            if (clearHistoryVisible) {
                SettingDivider()
                SettingRow(
                    label = { SettingLabel(stringResource(R.string.history_clear), color = DictusColors.Destructive) },
                    modifier = Modifier
                        .clickable(enabled = clearHistoryEnabled) { showClearHistory = true }
                        .testTag("settings_clear_history"),
                ) {
                    if (historyCount > 0) {
                        Text(
                            text = NumberFormat.getIntegerInstance().format(historyCount),
                            color = LocalDictusColors.current.textSecondary,
                            fontSize = 17.sp,
                        )
                    }
                }
            }
        }

        // ---------- SECTION: Clavier ----------
        // iOS order: keyboard language, layout, haptics, sounds, autocorrect, reset.
        // No ABC / 123 row since #288: the keyboard always opens on letters (iOS #888).
        // No layout row since #134: each language has its own, chosen from the keyboard (#191).
        // Keyboard sounds and suggestions are Android-only, next to their closest iOS row.
        SectionHeader(text = stringResource(R.string.settings_section_keyboard))
        SettingsCard {
            SettingMenuRow(
                label = stringResource(R.string.settings_keyboard_language),
                options = keyboardLanguageOptions(),
                selected = keyboardLanguage,
                onSelect = { viewModel.setKeyboardLanguage(it) },
            )
            SettingDivider()
            // The languages ☰ cycles through (#486), hidden until `debug_layout_picker_visible`.
            if (activeLanguagesVisible) {
                SettingNavRow(
                    label = stringResource(R.string.settings_active_languages),
                    onClick = { showActiveLanguages = true },
                    modifier = Modifier.testTag("settings.keyboard.activeLanguages"),
                )
                SettingDivider()
            }
            // iOS `layoutSection` (KeyboardSettingsView.swift:184-186): the number row comes right
            // after the language and layout, for every language. Hidden until the debug switch
            // `debug_number_row_visible` is on (#135).
            if (numberRowSettingVisible) {
                SettingToggleRow(
                    label = stringResource(R.string.settings_number_row),
                    checked = numberRowEnabled,
                    onToggle = { viewModel.toggleNumberRow() },
                    modifier = Modifier.testTag("settings.keyboard.numberRow"),
                )
                SettingDivider()
            }
            SettingToggleRow(
                label = stringResource(R.string.settings_haptic_feedback),
                checked = hapticsEnabled,
                onToggle = { viewModel.toggleHaptics() },
            )
            SettingDivider()
            SettingToggleRow(
                label = stringResource(R.string.settings_keyboard_sounds),
                checked = keySoundsEnabled,
                onToggle = { viewModel.toggleKeySounds() },
            )
            SettingDivider()
            SettingNavRow(
                label = stringResource(R.string.settings_sounds),
                onClick = onNavigateToSoundSettings,
            )
            SettingDivider()
            SettingToggleRow(
                label = stringResource(R.string.settings_suggestions),
                checked = suggestionsEnabled,
                onToggle = { viewModel.toggleSuggestions() },
            )
            SettingDivider()
            SettingToggleRow(
                label = stringResource(R.string.settings_autocorrect),
                checked = autocorrectEnabled,
                onToggle = { viewModel.toggleAutocorrect() },
            )
            SettingDivider()
            // iOS 2.1 always keeps it (#1127); here it waits for this switch (#441).
            SettingToggleRow(
                label = stringResource(R.string.settings_keep_autocorrect_mid_field),
                checked = keepAutocorrectMidFieldEnabled,
                onToggle = { viewModel.toggleKeepAutocorrectMidField() },
            )
            SettingDivider()
            // iOS shows Paste whenever Full Access is on; here it waits for this switch (#420).
            SettingToggleRow(
                label = stringResource(R.string.settings_toolbar_paste),
                checked = pasteOfferEnabled,
                onToggle = { viewModel.togglePasteOffer() },
            )
            SettingDivider()
            SettingToggleRow(
                label = stringResource(R.string.settings_text_replacements),
                checked = textReplacementsEnabled,
                onToggle = { viewModel.toggleTextReplacements() },
            )
            SettingDivider()
            SettingActionRow(
                label = stringResource(R.string.settings_reset_learned_words),
                onClick = { showResetLearnedWords = true },
                labelColor = DictusColors.Destructive,
            )
        }
        // iOS's footer while the row is on (KeyboardSettingsView.swift:189-195): without it, the row
        // missing in landscape reads as a bug.
        if (numberRowSettingVisible && numberRowEnabled) {
            SettingFooter(stringResource(R.string.settings_number_row_footer))
        }

        // ---------- Swipe typing (#432) ----------
        // iOS KeyboardSettingsView `swipeTypingSection` (KeyboardSettingsView.swift:215-226 at
        // 36049b92): its own section with no header, the trail greyed while swipe typing is off,
        // and a footer. Hidden until the debug switch `debug_swipe_setting_visible` is on.
        if (swipeSettingVisible) {
            Spacer(modifier = Modifier.height(16.dp))
            SettingsCard {
                SettingToggleRow(
                    label = stringResource(R.string.settings_swipe_typing),
                    checked = swipeTypingEnabled,
                    onToggle = { viewModel.toggleSwipeTyping() },
                    modifier = Modifier.testTag("settings.keyboard.swipeTyping"),
                )
                SettingDivider()
                // The trail only ever draws while swipe typing is on.
                SettingToggleRow(
                    label = stringResource(R.string.settings_swipe_trail),
                    checked = swipeTrailEnabled,
                    onToggle = { viewModel.toggleSwipeTrail() },
                    enabled = swipeTypingEnabled,
                    modifier = Modifier.testTag("settings.keyboard.swipeTrail"),
                )
            }
            Text(
                text = stringResource(R.string.settings_swipe_typing_footer),
                color = LocalDictusColors.current.textSecondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(start = 32.dp, top = 8.dp, end = 32.dp),
            )
        }

        // ---------- SECTION: Corrections ----------
        // iOS KeyboardSettingsView's `correctionsSection` (#433): one switch and its footer. Hidden
        // until Pierre has tested it on his phone (`debug_bilingual_setting_visible`).
        bilingualRow?.let { row ->
            SectionHeader(text = stringResource(R.string.settings_section_corrections))
            SettingsCard {
                SettingToggleRow(
                    label = stringResource(R.string.settings_bilingual_autocorrect),
                    checked = row.checked,
                    onToggle = { viewModel.toggleBilingualAutocorrect() },
                    enabled = row.offered,
                    modifier = Modifier.testTag("settings.keyboard.bilingualAutocorrect"),
                )
            }
            if (!row.offered) SettingFooter(stringResource(R.string.settings_bilingual_autocorrect_unavailable))
            SettingFooter(stringResource(R.string.settings_bilingual_autocorrect_footer))
        }

        // ---------- SECTION: Apparence (Android-only) ----------
        SectionHeader(text = stringResource(R.string.settings_section_appearance))
        SettingsCard {
            SettingMenuRow(
                label = stringResource(R.string.settings_theme),
                options = listOf(
                    "dark" to stringResource(R.string.settings_theme_dark),
                    "light" to stringResource(R.string.settings_theme_light),
                    "auto" to stringResource(R.string.settings_theme_auto),
                ),
                selected = theme,
                onSelect = { viewModel.setTheme(it) },
            )
            SettingDivider()
            SettingMenuRow(
                label = stringResource(R.string.settings_ui_language_label),
                options = listOf(
                    "system" to stringResource(R.string.settings_ui_language_system),
                    "fr" to stringResource(R.string.settings_ui_language_french),
                    "en" to stringResource(R.string.settings_ui_language_english),
                ),
                selected = uiLanguage,
                onSelect = { viewModel.setUiLanguage(it) },
            )
        }

        // ---------- SECTION: À propos ----------
        // iOS order: version, send feedback, GitHub, licences, debug logs, export logs.
        // Legal notices is Android-only, next to the other web link.
        SectionHeader(text = stringResource(R.string.settings_section_about))
        SettingsCard {
            // Five taps open the hidden transcription debug log (#295), in release builds too, as on iOS.
            val versionTaps = remember { MultiTapCounter() }
            SettingInfoRow(
                label = stringResource(R.string.settings_version),
                value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                modifier = Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {
                    if (versionTaps.onTap(SystemClock.uptimeMillis())) onNavigateToTranscriptionDebug()
                },
            )
            // Every change of the running version, after Version as on iOS (#442). Only with the
            // debug switch on and notes for this version.
            if (whatsNewRowVisible) {
                SettingDivider()
                SettingNavRow(
                    label = stringResource(R.string.settings_whats_new),
                    onClick = onNavigateToWhatsNew,
                )
            }
            SettingDivider()
            SettingNavRow(
                label = stringResource(R.string.feedback_title),
                onClick = onNavigateToFeedback,
            )
            SettingDivider()
            SettingLinkRow(
                label = stringResource(R.string.settings_github),
                url = "https://github.com/getdictus/dictus-android",
                context = context,
            )
            SettingDivider()
            SettingLinkRow(
                label = stringResource(R.string.settings_privacy),
                url = stringResource(R.string.settings_privacy_url),
                context = context,
            )
            SettingDivider()
            SettingLinkRow(
                label = stringResource(R.string.settings_terms),
                url = stringResource(R.string.settings_terms_url),
                context = context,
            )
            SettingDivider()
            SettingNavRow(
                label = stringResource(R.string.settings_licences),
                onClick = onNavigateToLicences,
            )
            SettingDivider()
            SettingNavRow(
                label = stringResource(R.string.settings_debug_logs),
                onClick = onNavigateToDebugLogs,
            )
            SettingDivider()
            SettingActionRow(
                label = stringResource(R.string.settings_export_logs),
                onClick = {
                    val logFile = TimberSetup.getLogFile()
                    if (logFile != null) {
                        val uri = LogExporter.exportLogs(
                            context,
                            logFile,
                            LogExporter.DictationSettings(activeModel = activeModel, language = language),
                        )
                        if (uri != null) {
                            val shareIntent = LogExporter.createShareIntent(uri)
                            context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.settings_export_logs_chooser)))
                        } else {
                            Toast.makeText(
                                context,
                                context.getString(R.string.settings_export_logs_error),
                                Toast.LENGTH_SHORT,
                            ).show()
                        }
                    } else {
                        Toast.makeText(
                            context,
                            context.getString(R.string.settings_export_logs_error),
                            Toast.LENGTH_SHORT,
                        ).show()
                    }
                },
            )
        }

        // ---------- SECTION: Développeur (Debug builds only) ----------
        // iOS SettingsView's `#if DEBUG` Developer section: the forced Pro entitlement (#460),
        // so Pro features stay testable on a device while nothing is for sale.
        if (BuildConfig.DEBUG) {
            SectionHeader(text = stringResource(R.string.settings_section_developer))
            SettingsCard {
                SettingToggleRow(
                    label = stringResource(R.string.settings_debug_force_pro),
                    checked = debugProForced,
                    onToggle = { viewModel.toggleDebugProEntitlementForced() },
                )
            }
            SettingFooter(
                stringResource(
                    if (debugProForced) R.string.settings_debug_force_pro_on else R.string.settings_debug_force_pro_off,
                ),
            )
        }

        Spacer(modifier = Modifier.height(32.dp))
    }

    if (showActiveLanguages && activeLanguagesVisible) {
        ActiveLanguagesDialog(
            options = activeLanguageOptions,
            onToggle = { code, active -> viewModel.setKeyboardLanguageActive(code, active) },
            onDismiss = { showActiveLanguages = false },
        )
    }

    if (showClearHistory) {
        AlertDialog(
            onDismissRequest = { showClearHistory = false },
            title = { Text(stringResource(R.string.history_clear_title)) },
            text = { Text(stringResource(R.string.history_clear_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearHistory()
                        showClearHistory = false
                    },
                ) { Text(stringResource(R.string.history_clear_confirm), color = DictusColors.Destructive) }
            },
            dismissButton = {
                TextButton(onClick = { showClearHistory = false }) { Text(stringResource(R.string.dialog_cancel)) }
            },
        )
    }

    if (showResetLearnedWords) {
        AlertDialog(
            onDismissRequest = { showResetLearnedWords = false },
            title = { Text(stringResource(R.string.settings_reset_learned_words_title)) },
            text = { Text(stringResource(R.string.settings_reset_learned_words_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.resetLearnedWords()
                        showResetLearnedWords = false
                    },
                ) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.settings_reset_learned_words_confirm,
                            learnedWordCount,
                            learnedWordCount,
                        ),
                        color = DictusColors.Destructive,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetLearnedWords = false }) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Section header
// ---------------------------------------------------------------------------

/**
 * Section header label in sentence case (iOS grouped list header): 17sp SemiBold, muted color.
 */
@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        color = LocalDictusColors.current.textSecondary,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier
            .padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
            .semantics { heading() },
    )
}

// ---------------------------------------------------------------------------
// Settings card container
// ---------------------------------------------------------------------------

/**
 * Card-style container for a group of settings rows.
 *
 * Provides rounded corners and a Surface-coloured background that visually
 * separates each section, matching the iOS grouped settings appearance.
 *
 * WHY clip before background: The clip modifier must come before background so
 * that the background fill respects the rounded shape boundary.
 */
@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surface),
        content = content,
    )
}

// ---------------------------------------------------------------------------
// Setting rows
// ---------------------------------------------------------------------------

/**
 * Row with label + current value; tapping opens a dropdown menu of choices anchored to
 * the value, the Android counterpart of an iOS `.menu` picker. The pick is saved at once.
 *
 * @param options List of (value, displayLabel) pairs.
 */
@Composable
private fun SettingMenuRow(
    label: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    // An unknown stored value shows the first option, the default each row falls back to.
    val selectedLabel = options.firstOrNull { it.first == selected }?.second ?: options.first().second

    SettingRow(
        label = { SettingLabel(label) },
        modifier = Modifier.clickable { expanded = true },
    ) {
        Box {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // fill = false: the value keeps its width, and wraps only when the row is short (#350).
                Text(
                    text = selectedLabel,
                    color = DictusColors.Accent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal,
                    textAlign = TextAlign.End,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = Icons.Default.UnfoldMore,
                    contentDescription = null,
                    tint = DictusColors.Accent,
                    modifier = Modifier.size(18.dp),
                )
            }
            DropdownMenu(
                expanded = expanded,
                onDismissRequest = { expanded = false },
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                options.forEach { (value, optionLabel) ->
                    DropdownMenuItem(
                        text = { Text(optionLabel, color = MaterialTheme.colorScheme.onBackground) },
                        onClick = {
                            onSelect(value)
                            expanded = false
                        },
                        leadingIcon = {
                            if (value == selected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = DictusColors.Accent)
                            } else {
                                Spacer(Modifier.size(24.dp))
                            }
                        },
                        modifier = Modifier.semantics { this.selected = value == selected },
                    )
                }
            }
        }
    }
}

/**
 * Row with label + static info text (no interaction).
 */
@Composable
private fun SettingInfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    SettingRow(label = { SettingLabel(label) }, modifier = modifier) {
        Text(
            text = value,
            color = LocalDictusColors.current.textSecondary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Normal,
            textAlign = TextAlign.End,
        )
    }
}

/**
 * Row with label + custom toggle switch. A row not [enabled] ignores taps and greys its switch only,
 * as a disabled iOS Toggle in a settings list: the label keeps its colour (iOS « Afficher la
 * trace » with swipe typing off, #432).
 */
@Composable
private fun SettingToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    SettingRow(
        label = { SettingLabel(label) },
        modifier = modifier.clickable(enabled = enabled, onClick = onToggle),
    ) {
        DictusToggle(
            checked = checked,
            onToggle = onToggle,
            enabled = enabled,
            modifier = Modifier.alpha(if (enabled) 1f else DisabledAlpha),
        )
    }
}

/** Muted text under a card, the Android counterpart of an iOS section footer. */
@Composable
private fun SettingFooter(text: String) {
    Text(
        text = text,
        color = LocalDictusColors.current.textSecondary,
        fontSize = 13.sp,
        modifier = Modifier.padding(start = 32.dp, top = 8.dp, end = 32.dp),
    )
}

/** A disabled switch's opacity. */
private const val DisabledAlpha = 0.4f

/**
 * Row that fires an action on tap (no secondary text, no chevron icon).
 */
@Composable
private fun SettingActionRow(
    label: String,
    onClick: () -> Unit,
    labelColor: Color = MaterialTheme.colorScheme.onBackground,
) {
    SettingRow(
        label = { SettingLabel(label, color = labelColor) },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

/**
 * Row that navigates to another screen on tap (chevron icon, no URL).
 */
@Composable
private fun SettingNavRow(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    SettingRow(
        label = { SettingLabel(label) },
        modifier = modifier.clickable(onClick = onClick),
    ) {
        SettingChevron()
    }
}

/**
 * Row that opens a URL in the browser on tap.
 */
@Composable
private fun SettingLinkRow(
    label: String,
    url: String,
    context: android.content.Context,
) {
    SettingRow(
        label = { SettingLabel(label) },
        modifier = Modifier.clickable {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
            context.startActivity(intent)
        },
    ) {
        SettingChevron()
    }
}

@Composable
private fun SettingLabel(text: String, color: Color = MaterialTheme.colorScheme.onBackground) {
    Text(
        text = text,
        color = color,
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
    )
}

@Composable
private fun SettingChevron() {
    Icon(
        imageVector = Icons.Default.ChevronRight,
        contentDescription = null,
        tint = LocalDictusColors.current.textSecondary,
    )
}

/**
 * Thin horizontal divider between setting rows.
 *
 * 1dp, muted color, inset by 16dp on the left to match row label alignment.
 */
@Composable
private fun SettingDivider() {
    HorizontalDivider(
        color = LocalDictusColors.current.borderSubtle,
        thickness = 1.dp,
        modifier = Modifier.padding(start = 16.dp),
    )
}

// ---------------------------------------------------------------------------
// Custom Toggle
// ---------------------------------------------------------------------------

/**
 * Dictus-branded toggle switch.
 *
 * Dimensions: 51dp wide × 31dp tall, corner 16dp.
 * On state:  fill #22C55E, knob aligned right.
 * Off state: fill #6B6B70, knob aligned left.
 * Knob is a white circle 27dp, padded 2dp from each edge.
 * Position animates between states.
 *
 * WHY custom (not Material Switch): Material Switch does not match the design
 * spec (51x31dp, specific corner radius, specific on/off colors). A custom
 * Composable is 30 lines and gives pixel-perfect control.
 */
@Composable
fun DictusToggle(
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val toggleWidth = 51.dp
    val toggleHeight = 31.dp
    val knobSize = 27.dp
    val knobPadding = 2.dp
    val cornerRadius = 16.dp

    val knobOffset by animateDpAsState(
        targetValue = if (checked) toggleWidth - knobSize - knobPadding else knobPadding,
        label = "knob_offset",
    )

    val trackColor = if (checked) DictusColors.Success else LocalDictusColors.current.textSecondary

    Box(
        modifier = modifier
            .size(width = toggleWidth, height = toggleHeight)
            .clip(RoundedCornerShape(cornerRadius))
            .background(trackColor)
            .clickable(enabled = enabled, onClick = onToggle),
    ) {
        Box(
            modifier = Modifier
                .size(knobSize)
                .offset(x = knobOffset, y = knobPadding)
                .clip(CircleShape)
                .background(Color.White),
        )
    }
}
