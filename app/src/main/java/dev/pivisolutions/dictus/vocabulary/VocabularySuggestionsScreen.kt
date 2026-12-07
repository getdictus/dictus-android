package dev.pivisolutions.dictus.vocabulary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import dev.pivisolutions.dictus.R
import dev.pivisolutions.dictus.core.theme.DictusColors
import dev.pivisolutions.dictus.core.theme.LocalDictusColors
import dev.pivisolutions.dictus.core.vocabulary.VocabularySuggestion

/** « Suggestions depuis l’historique » wired to its [VocabularySuggestionsViewModel] (#211). */
@Composable
fun VocabularySuggestionsRoute(
    onBack: () -> Unit,
    viewModel: VocabularySuggestionsViewModel = hiltViewModel(),
) {
    val suggestions by viewModel.suggestions.collectAsState()
    val entries by viewModel.entries.collectAsState()
    var editing by remember { mutableStateOf<VocabularyEditorSubject.Suggested?>(null) }

    VocabularySuggestionsScreen(
        suggestions = suggestions,
        onBack = onBack,
        onAdd = { editing = VocabularyEditorSubject.Suggested(variantsLine = it.variantsLine, term = it.term ?: "") },
        onIgnore = viewModel::ignore,
    )

    editing?.let { subject ->
        VocabularyEditorSheet(
            subject = subject,
            entries = entries,
            onSave = viewModel::save,
            onDismiss = { editing = null },
        )
    }
}

/**
 * The top suggestions from History, iOS `VocabularySuggestionsView` (#211) without its step 2
 * section: first the words the keyboard learned that the engine wrote differently (« Ajouter »
 * fills the term and the spellings seen), then the unknown words History alone turned up
 * (« Ajouter » fills only the spellings). « Ignorer » hides a suggestion for good. The numbering
 * runs across both sections, as on iOS: the top ten is read whatever their kind.
 *
 * @param suggestions null until the first run has finished.
 */
@Composable
fun VocabularySuggestionsScreen(
    suggestions: List<VocabularySuggestion>?,
    onBack: () -> Unit,
    onAdd: (VocabularySuggestion) -> Unit,
    onIgnore: (VocabularySuggestion) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()),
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
                    contentDescription = stringResource(R.string.vocabulary_back_cd),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                text = stringResource(R.string.vocabulary_suggestions_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.semantics { heading() },
            )
        }

        when {
            suggestions == null -> Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 48.dp)
                    .testTag("vocabulary_suggestions_loading"),
                contentAlignment = Alignment.Center,
            ) { CircularProgressIndicator(color = DictusColors.Accent) }

            suggestions.isEmpty() -> {
                Spacer(modifier = Modifier.height(16.dp))
                VocabularyCard {
                    Text(
                        text = stringResource(R.string.vocabulary_suggestions_empty),
                        color = LocalDictusColors.current.textSecondary,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }

            else -> {
                val paired = suggestions.filter { it.isPaired }
                val historyOnly = suggestions.filterNot { it.isPaired }
                if (paired.isNotEmpty()) {
                    SuggestionSection(
                        header = stringResource(R.string.vocabulary_suggestions_learned_header),
                        footer = stringResource(R.string.vocabulary_suggestions_learned_footer),
                        suggestions = paired,
                        firstRank = 1,
                        onAdd = onAdd,
                        onIgnore = onIgnore,
                    )
                }
                if (historyOnly.isNotEmpty()) {
                    SuggestionSection(
                        header = stringResource(R.string.vocabulary_suggestions_unknown_header),
                        footer = stringResource(R.string.vocabulary_suggestions_unknown_footer),
                        suggestions = historyOnly,
                        firstRank = paired.size + 1,
                        onAdd = onAdd,
                        onIgnore = onIgnore,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun SuggestionSection(
    header: String,
    footer: String,
    suggestions: List<VocabularySuggestion>,
    firstRank: Int,
    onAdd: (VocabularySuggestion) -> Unit,
    onIgnore: (VocabularySuggestion) -> Unit,
) {
    SectionHeader(header)
    VocabularyCard {
        suggestions.forEachIndexed { index, suggestion ->
            if (index > 0) Divider()
            key(suggestion.id) {
                SuggestionRow(
                    suggestion = suggestion,
                    rank = firstRank + index,
                    onAdd = { onAdd(suggestion) },
                    onIgnore = { onIgnore(suggestion) },
                )
            }
        }
    }
    Footer(footer)
}

/** One suggestion: its rank, the spelling to keep, what Dictus wrote, the count, two actions. */
@Composable
private fun SuggestionRow(
    suggestion: VocabularySuggestion,
    rank: Int,
    onAdd: () -> Unit,
    onIgnore: () -> Unit,
) {
    val secondary = LocalDictusColors.current.textSecondary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp)
            .testTag("vocabulary_suggestion_$rank"),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = rank.toString(),
            color = secondary,
            fontSize = 13.sp,
            textAlign = TextAlign.End,
            modifier = Modifier
                .widthIn(min = 18.dp)
                .padding(top = 2.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            val term = suggestion.term
            if (term != null) {
                // Paired: the user's spelling, then what the engine wrote.
                RowLabel(term)
                Caption(stringResource(R.string.vocabulary_suggestions_written_as, suggestion.variantsLine))
            } else {
                RowLabel(suggestion.forms.firstOrNull() ?: suggestion.id)
                if (suggestion.forms.size > 1) {
                    Caption(stringResource(R.string.vocabulary_suggestions_also_written, suggestion.forms.drop(1).joinToString(", ")))
                }
            }
            Caption(
                pluralStringResource(R.plurals.vocabulary_suggestions_dictations, suggestion.dictationCount, suggestion.dictationCount),
            )
            Row {
                TextButton(onClick = onAdd, modifier = Modifier.testTag("vocabulary_suggestion_${rank}_add")) {
                    Text(stringResource(R.string.vocabulary_suggestions_add), color = DictusColors.Accent)
                }
                TextButton(onClick = onIgnore, modifier = Modifier.testTag("vocabulary_suggestion_${rank}_ignore")) {
                    Text(stringResource(R.string.vocabulary_suggestions_ignore), color = secondary)
                }
            }
        }
    }
}

@Composable
private fun Caption(text: String) {
    Text(text = text, color = LocalDictusColors.current.textSecondary, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
}
