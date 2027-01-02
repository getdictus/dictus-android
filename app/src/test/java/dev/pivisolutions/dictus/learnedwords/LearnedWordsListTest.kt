package dev.pivisolutions.dictus.learnedwords

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.suggestion.LearnedWordReview
import dev.pivisolutions.dictus.ime.suggestion.PersonalDictionary
import dev.pivisolutions.dictus.ui.settings.FakeDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.IOException

/**
 * The « Mots appris » list when refreshes and deletions overlap (#564). The first six tests port
 * iOS `LearnedWordsListTests`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LearnedWordsListTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val store = HeldStore()

    /** Set to hold the next sort until it completes; taken by that sort. */
    private var gate: CompletableDeferred<Unit>? = null
    private val languages = mutableListOf<SupportedLanguage>()

    private val list = LearnedWordsList(store) { words, language ->
        languages += language
        gate?.also { gate = null }?.await()
        LearnedWordReview.entries(words, null)
    }

    private suspend fun learn(vararg words: String) {
        store.edit { it[PreferenceKeys.PERSONAL_DICTIONARY] = it[PreferenceKeys.PERSONAL_DICTIONARY].orEmpty() + words }
    }

    private fun shown() = list.entries.value?.map { it.word }

    private suspend fun stored() = store.data.first()[PreferenceKeys.PERSONAL_DICTIONARY]

    private fun holdNextSort() = CompletableDeferred<Unit>().also { gate = it }

    @Test
    fun `a refresh publishes the store's words`() = runTest(dispatcher) {
        learn("grokbot")
        assertNull("nothing is shown before the first refresh", shown())
        list.refresh()
        assertEquals(listOf("grokbot"), shown())
    }

    @Test
    fun `a refresh started before a deletion does not bring the word back`() = runTest(dispatcher) {
        learn("maeche", "grokbot")
        list.refresh()
        val held = holdNextSort()
        val early = launch { list.refresh() }

        list.delete("maeche")
        held.complete(Unit)
        early.join()

        assertEquals(listOf("grokbot"), shown())
    }

    @Test
    fun `a deletion alone invalidates a refresh still sorting`() = runTest(dispatcher) {
        learn("maeche", "grokbot")
        list.refresh()
        val held = holdNextSort()
        val early = launch { list.refresh() }
        // The deletion is still writing: no later refresh can have replaced the early one.
        store.hold = CompletableDeferred()
        val deletion = launch { list.delete("maeche") }
        held.complete(Unit)
        early.join()

        assertEquals(listOf("grokbot"), shown())
        store.hold?.complete(Unit)
        deletion.join()
        assertEquals(listOf("grokbot"), shown())
    }

    @Test
    fun `an earlier refresh ending after a later one does not publish`() = runTest(dispatcher) {
        learn("grokbot")
        val held = holdNextSort()
        val early = launch { list.refresh() }
        learn("wisprflow")
        list.refresh()
        held.complete(Unit)
        early.join()

        assertEquals(listOf("grokbot", "wisprflow"), shown())
    }

    @Test
    fun `a cancelled refresh publishes nothing`() = runTest(dispatcher) {
        learn("grokbot")
        holdNextSort()
        val refresh = launch { list.refresh() }
        refresh.cancelAndJoin()

        assertNull(shown())
    }

    @Test
    fun `a deletion drops the row and forgets that word only`() = runTest(dispatcher) {
        learn("maeche", "grokbot")
        list.refresh()
        list.delete("maeche")

        assertEquals(listOf("grokbot"), shown())
        assertEquals(setOf("grokbot"), stored())
    }

    // Android only: the list follows the store while it is open.

    @Test
    fun `a word learned while a deletion is writing shows up without the deleted one`() = runTest(dispatcher) {
        learn("maeche", "grokbot")
        val follow = launch { list.changes.collectLatest { list.refresh() } }
        val held = CompletableDeferred<Unit>()
        store.hold = held
        val deletion = launch { list.delete("maeche") }
        store.hold = null
        learn("wisprflow")

        assertEquals(listOf("grokbot", "wisprflow"), shown())
        held.complete(Unit)
        deletion.join()
        assertEquals(listOf("grokbot", "wisprflow"), shown())
        follow.cancel()
    }

    @Test
    fun `leaving the screen right after the gesture still deletes the word`() = runTest(dispatcher) {
        learn("maeche", "grokbot")
        list.refresh()
        store.hold = CompletableDeferred()
        val deletion = launch { list.delete("maeche") }
        deletion.cancel()
        store.hold?.complete(Unit)
        deletion.join()

        assertEquals(setOf("grokbot"), stored())
    }

    @Test
    fun `a deletion that could not be written brings the row back`() = runTest(dispatcher) {
        learn("maeche", "grokbot")
        list.refresh()
        store.failure = IOException("disk full")
        list.delete("maeche")

        assertEquals(listOf("grokbot", "maeche"), shown())
    }

    @Test
    fun `an old entry stored with a capital is listed once, in lowercase, and deleted whole`() = runTest(dispatcher) {
        learn("Maeche", "maeche", "Grokbot")
        list.refresh()
        assertEquals(listOf("grokbot", "maeche"), shown())
        list.delete("maeche")

        assertEquals(setOf("Grokbot"), stored())
        assertEquals(listOf("grokbot"), shown())
    }

    @Test
    fun `the words are compared with the keyboard's language, followed when it changes`() = runTest(dispatcher) {
        val follow = launch { list.changes.collectLatest { list.refresh() } }
        store.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "de" }
        store.edit { it[PreferenceKeys.THEME] = "dark" }

        assertEquals(listOf(SupportedLanguage.FRENCH, SupportedLanguage.GERMAN), languages)
        follow.cancel()
    }

    @Test
    fun `the keyboard forgets the word deleted here`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, backgroundScope)
        keyboard.learnWord("maeche")
        keyboard.learnWord("grokbot")
        list.refresh()
        list.delete("maeche")

        assertEquals(setOf("grokbot"), keyboard.learnedWords.value)
    }
}

/** A store whose next writes wait for [hold], or fail with [failure]. */
private class HeldStore(private val store: DataStore<Preferences> = FakeDataStore()) : DataStore<Preferences> by store {
    var hold: CompletableDeferred<Unit>? = null
    var failure: IOException? = null

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        hold?.await()
        failure?.let { throw it }
        return store.updateData(transform)
    }
}
