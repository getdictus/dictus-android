package dev.pivisolutions.dictus.core.vocabulary

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/** iOS `VocabularySuggestionPairingTests`, case for case (#211): learned words as the correct spelling. */
class VocabularySuggestionPairingTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val learned = listOf("hermes", "parakeet", "whisperkit", "dictus")

    /** The app's predicate counts learned words as known, so this one does too. */
    private val miner = VocabularySuggestionMiner { word ->
        word.lowercase() in DICTIONARY || word.lowercase() in learned
    }

    private fun mine(
        texts: List<String>,
        learned: List<String> = this.learned,
        vocabulary: List<VocabularyEntry> = emptyList(),
        ignored: Set<String> = emptySet(),
    ): List<VocabularySuggestion> = miner.suggestions(
        dictations = texts.mapIndexed { offset, text ->
            VocabularySuggestionMiner.Dictation(offset.toLong(), text, 1_000_000_000L - offset * 60_000L)
        },
        learnedWords = learned,
        vocabulary = vocabulary,
        ignored = ignored,
    )

    @Test
    fun aMisheardLearnedWordIsSuggestedWithItsSpellingPrefilled() {
        val suggestion = mine(listOf("je vois airmes demain", "réunion avec airmes")).first()
        assertEquals("hermes", suggestion.term)
        assertEquals(listOf("airmes"), suggestion.forms)
        assertEquals(2, suggestion.dictationCount)
        assertEquals("learned:hermes", suggestion.id)
    }

    @Test
    fun oneDictationIsEnoughWhenTheSpellingIsTheUsers() {
        assertEquals(listOf("hermes"), mine(listOf("je vois airmes demain")).map { it.term })
    }

    @Test
    fun aLearnedWordWrittenRightIsNotASuggestion() {
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("Dictus marche", "avec Dictus et dictus")))
    }

    @Test
    fun theTermTakesTheUsersCapitalisationFromHistory() {
        assertEquals("Hermes", mine(listOf("réunion avec Hermes demain", "je vois airmes", "Hermes est là")).first().term)
    }

    @Test
    fun aCapitalOnlyAtTheStartOfASentenceIsNotTheUsersCapitalisation() {
        assertEquals("hermes", mine(listOf("Hermes est là", "je vois airmes")).first().term)
    }

    @Test
    fun withoutAnExactOccurrenceTheTermIsTheLowercaseLearnedWord() {
        assertEquals("parakeet", mine(listOf("avec Parakit")).first().term)
    }

    @Test
    fun aWordHeardAsTwoWordsIsSuggestedAsOneVariant() {
        val result = mine(listOf("on a parlé de whisper kit", "avec her mes demain"))
        assertEquals(setOf("whisperkit", "hermes"), result.mapNotNull { it.term }.toSet())
        assertEquals(listOf("whisper kit"), result.first { it.term == "whisperkit" }.forms)
        assertEquals(listOf("her mes"), result.first { it.term == "hermes" }.forms)
    }

    @Test
    fun spellingsOfOneLearnedWordAreGroupedUnderIt() {
        val result = mine(listOf("je vois airmes", "avec her mes", "pour airmès", "je vois airmes"))
        val suggestion = result.first()
        assertEquals(1, result.size)
        assertEquals("most frequent first, then alphabetical", listOf("airmes", "airmès", "her mes"), suggestion.forms)
        assertEquals(4, suggestion.dictationCount)
        assertEquals(4, suggestion.occurrences)
    }

    @Test
    fun ordinaryWordsNeverPairWithALearnedWord() {
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("la maison et la raison", "dit tu", "cloud code")))
    }

    @Test
    fun aSpanDoesNotCrossASentence() {
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("Je vois her. Mes projets")))
    }

    @Test
    fun pairedSuggestionsRankBeforeHistoryOnlyOnes() {
        val result = mine(listOf("zorgblat zorgblat", "zorgblat et zorgblat", "zorgblat", "je vois airmes"))
        assertEquals(listOf(true, false), result.map { it.isPaired })
        assertEquals(listOf("zorgblat"), result.last().forms)
    }

    @Test
    fun aPairedSpellingIsNotShownAgainAsAnUnknownWord() {
        val result = mine(listOf("je vois airmes", "réunion avec airmes"))
        assertEquals(1, result.size)
        assertTrue(result[0].isPaired)
    }

    @Test
    fun ignoringAPairedSuggestionHidesIt() = runBlocking {
        val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
        try {
            val list = VocabularySuggestionIgnoreList(
                PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "prefs.preferences_pb") },
            )
            list.ignore(mine(listOf("je vois airmes")).first())
            assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("je vois airmes", "avec her mes"), ignored = list.keys.first()))
        } finally {
            scope.coroutineContext.job.cancelAndJoin()
        }
    }

    @Test
    fun aVariantAlreadyStoredIsNotSuggestedAgain() {
        val entry = requireNotNull(VocabularyEntry.create("Hermes", listOf("airmes")))
        assertEquals(emptyList<VocabularySuggestion>(), mine(listOf("je vois airmes"), vocabulary = listOf(entry)))
        // A new spelling of a stored term is still offered; the sheet merges it.
        assertEquals(listOf(listOf("her mes")), mine(listOf("avec her mes"), vocabulary = listOf(entry)).map { it.forms })
    }

    @Test
    fun aNewLearnedWordIsReadInLowercaseComposedForm() {
        assertEquals("hermès", mine(listOf("je vois airmes"), learned = listOf("HERMÈS")).first().term)
    }

    @Test
    fun noLearnedWordsLeavesOnlyTheHistoryOnlyPath() {
        assertEquals(listOf(false), mine(listOf("zorgblat", "zorgblat"), learned = emptyList()).map { it.isPaired })
    }

    private companion object {
        val DICTIONARY = setOf(
            "je", "vois", "demain", "avec", "le", "projet", "her", "mes", "air", "on", "a",
            "parlé", "de", "et", "la", "une", "réunion", "pour", "the", "is", "with", "cloud",
            "code", "maison", "raison", "écrit", "sur", "whisper", "kit", "dit", "tu",
        )
    }
}
