package dev.pivisolutions.dictus.learnedwords

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.RemoveCircle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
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
import dev.pivisolutions.dictus.ime.suggestion.LearnedWordReview
import dev.pivisolutions.dictus.vocabulary.Divider
import dev.pivisolutions.dictus.vocabulary.Footer
import dev.pivisolutions.dictus.vocabulary.RowLabel
import dev.pivisolutions.dictus.vocabulary.SectionHeader

/** The « Mots appris » screen wired to its [LearnedWordsViewModel]. */
@Composable
fun LearnedWordsRoute(onBack: () -> Unit, viewModel: LearnedWordsViewModel = hiltViewModel()) {
    val entries by viewModel.entries.collectAsState()
    LearnedWordsScreen(entries = entries, onBack = onBack, onDelete = viewModel::delete)
}

/**
 * Réglages › Clavier › « Voir les mots appris » (#564, port of iOS `LearnedWordsView`): the words
 * the keyboard learned, the doubtful ones first with the common word each is near, and a way to
 * forget one of them. The doubtful words are only shown: a word leaves when the user deletes it.
 *
 * Three ways to delete, as Android lists offer: swipe the row left, « Modifier » then the red
 * button, or TalkBack's « Supprimer » action on the row.
 *
 * @param entries null while the first list is being prepared.
 */
@Composable
fun LearnedWordsScreen(
    entries: List<LearnedWordReview.Entry>?,
    onBack: () -> Unit,
    onDelete: (String) -> Unit,
) {
    var editing by rememberSaveable { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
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
                    contentDescription = stringResource(R.string.settings_close_cd),
                    tint = MaterialTheme.colorScheme.onBackground,
                )
            }
            Text(
                text = stringResource(R.string.learned_words_title),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .weight(1f)
                    .semantics { heading() },
            )
            if (!entries.isNullOrEmpty()) {
                TextButton(onClick = { editing = !editing }, modifier = Modifier.testTag("learned_words_edit")) {
                    Text(
                        text = stringResource(if (editing) R.string.learned_words_done else R.string.learned_words_edit),
                        color = DictusColors.Accent,
                        fontSize = 16.sp,
                    )
                }
            }
        }

        when {
            entries == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = DictusColors.Accent, modifier = Modifier.testTag("learned_words_loading"))
            }
            entries.isEmpty() -> EmptyState()
            else -> {
                val (doubtful, others) = entries.partition { it.isDoubtful }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 32.dp),
                ) {
                    if (doubtful.isNotEmpty()) {
                        item(key = DOUBTFUL_HEADER) { SectionHeader(stringResource(R.string.learned_words_doubtful)) }
                        wordRows(doubtful, editing, onDelete)
                        item(key = DOUBTFUL_FOOTER) { Footer(stringResource(R.string.learned_words_doubtful_footer)) }
                    }
                    if (others.isNotEmpty()) {
                        // « Autres mots » only makes sense after the doubtful ones.
                        item(key = OTHERS_HEADER) {
                            if (doubtful.isNotEmpty()) {
                                SectionHeader(stringResource(R.string.learned_words_others))
                            } else {
                                Box(Modifier.padding(top = 16.dp))
                            }
                        }
                        wordRows(others, editing, onDelete)
                    }
                }
            }
        }
    }
}

// Keys no learned word can have: a word never holds a space.
private const val DOUBTFUL_HEADER = "doubtful header"
private const val DOUBTFUL_FOOTER = "doubtful footer"
private const val OTHERS_HEADER = "others header"

/** One card of rows, drawn row by row so that a thousand words stay lazy. */
private fun LazyListScope.wordRows(
    entries: List<LearnedWordReview.Entry>,
    editing: Boolean,
    onDelete: (String) -> Unit,
) {
    itemsIndexed(entries, key = { _, entry -> "word " + entry.word }) { index, entry ->
        val top = if (index == 0) CARD_CORNER else 0.dp
        val bottom = if (index == entries.lastIndex) CARD_CORNER else 0.dp
        Column(
            modifier = Modifier
                .animateItem()
                .padding(horizontal = 16.dp)
                .clip(RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom))
                .background(MaterialTheme.colorScheme.surface),
        ) {
            if (index > 0) Divider()
            WordRow(entry, editing, onDelete = { onDelete(entry.word) })
        }
    }
}

private val CARD_CORNER = 12.dp

/** WHY confirmValueChange returns false: the row leaves with the list, as in `VocabularyScreen`. */
@Composable
private fun WordRow(entry: LearnedWordReview.Entry, editing: Boolean, onDelete: () -> Unit) {
    val deleteLabel = stringResource(R.string.learned_words_delete)
    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.EndToStart) onDelete()
            false
        },
    )
    SwipeToDismissBox(
        state = dismissState,
        enableDismissFromStartToEnd = false,
        enableDismissFromEndToStart = !editing,
        backgroundContent = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(DictusColors.Destructive)
                    .padding(horizontal = 20.dp),
                contentAlignment = Alignment.CenterEnd,
            ) {
                Icon(imageVector = Icons.Filled.Delete, contentDescription = null, tint = Color.White)
            }
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(MaterialTheme.colorScheme.surface),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (editing) {
                IconButton(onClick = onDelete, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(
                        imageVector = Icons.Filled.RemoveCircle,
                        contentDescription = stringResource(R.string.learned_words_delete_cd, entry.word),
                        tint = DictusColors.Destructive,
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .testTag("learned_words_row_${entry.word}")
                    .semantics(mergeDescendants = true) {
                        customActions = listOf(
                            CustomAccessibilityAction(deleteLabel) {
                                onDelete()
                                true
                            },
                        )
                    }
                    .padding(start = if (editing) 4.dp else 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                RowLabel(entry.word)
                entry.nearWord?.let { near ->
                    Text(
                        text = stringResource(R.string.learned_words_near, near),
                        color = LocalDictusColors.current.textSecondary,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyState() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Outlined.MenuBook,
            contentDescription = null,
            tint = LocalDictusColors.current.textSecondary,
            modifier = Modifier.size(48.dp),
        )
        Text(
            text = stringResource(R.string.learned_words_empty),
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Text(
            text = stringResource(R.string.learned_words_empty_message),
            color = LocalDictusColors.current.textSecondary,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
        )
    }
}
