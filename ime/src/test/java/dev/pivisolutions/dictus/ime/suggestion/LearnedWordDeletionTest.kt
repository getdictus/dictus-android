package dev.pivisolutions.dictus.ime.suggestion

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Deleting one learned word (#564): it leaves the store and a loaded keyboard, whatever write is in
 * flight, and nothing else moves. The first three tests port iOS `LearnedWordDeletionTests`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LearnedWordDeletionTest {

    private val dispatcher = UnconfinedTestDispatcher()
    private val scope = TestScope(dispatcher)
    private val store = HeldDataStore()

    private fun stored() = store.state.value[PreferenceKeys.PERSONAL_DICTIONARY]

    private suspend fun store(vararg words: String) {
        store.edit { it[PreferenceKeys.PERSONAL_DICTIONARY] = words.toSet() }
    }

    private fun PersonalDictionary.type(word: String, times: Int) = repeat(times) { recordWordTyped(word) }

    // What goes, what stays

    @Test
    fun `the word goes and the others stay`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        listOf("maeche", "wisprflow", "grokbot").forEach(keyboard::learnWord)

        PersonalDictionary.forget(store, "maeche")

        assertEquals(setOf("wisprflow", "grokbot"), stored())
        assertEquals(setOf("wisprflow", "grokbot"), keyboard.learnedWords.value)
        assertFalse(keyboard.isLearned("maeche"))
        // A new process reads the same thing.
        assertEquals(setOf("wisprflow", "grokbot"), PersonalDictionary(store, scope).learnedWords.value)
    }

    @Test
    fun `a word the keyboard learned meanwhile is kept`() = runTest(dispatcher) {
        store("maeche", "grokbot")
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        val deletion = launch { PersonalDictionary.forget(store, "maeche") }
        keyboard.learnWord("kubernetes")

        store.releaseCommit(1)
        store.releaseCommit(0)
        deletion.join()

        assertEquals(setOf("grokbot", "kubernetes"), stored())
        assertEquals(setOf("grokbot", "kubernetes"), keyboard.learnedWords.value)
    }

    @Test
    fun `forgetting a word that is no longer there changes nothing`() = runTest(dispatcher) {
        PersonalDictionary.forget(store, "maeche")
        assertNull(stored())

        store("grokbot")
        PersonalDictionary.forget(store, "maeche")
        assertEquals(setOf("grokbot"), stored())
    }

    @Test
    fun `every stored spelling of the word goes and the others stay as stored`() = runTest(dispatcher) {
        val decomposed = "e\u0301cole"
        store("École", "école", decomposed, "Dictus", "ecole", "e\u0301te\u0301")

        PersonalDictionary.forget(store, "école")

        assertEquals(setOf("Dictus", "ecole", "e\u0301te\u0301"), stored())
    }

    // Counters

    @Test
    fun `the deleted word starts counting again, the others keep their count`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        keyboard.type("maeche", 2)
        keyboard.type("grokbot", 2)
        keyboard.type("bonzai", 1)

        PersonalDictionary.forget(store, "maeche")

        keyboard.type("bonzai", 1)
        assertTrue("bonzai was typed twice in all", keyboard.isLearned("bonzai"))
        keyboard.type("maeche", 1)
        assertFalse("maeche was typed once since its deletion", keyboard.isLearned("maeche"))
        keyboard.type("maeche", 1)
        assertTrue(keyboard.isLearned("maeche"))
        assertEquals(setOf("maeche", "grokbot", "bonzai"), stored())
    }

    @Test
    fun `deleting the only learned word is not a reset`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        keyboard.type("maeche", 2)
        keyboard.type("bonzai", 1)

        PersonalDictionary.forget(store, "maeche")
        keyboard.type("bonzai", 1)

        assertTrue(keyboard.isLearned("bonzai"))
    }

    @Test
    fun `the reset starts every count over, a word not learned yet included`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        keyboard.type("maeche", 2)
        keyboard.type("grokbot", 2)
        keyboard.type("bonzai", 1)

        PersonalDictionary.clear(store)
        listOf("maeche", "grokbot", "bonzai").forEach { keyboard.type(it, 1) }

        assertTrue(keyboard.learnedWords.value.isEmpty())
        assertNull(stored())
    }

    // A write in flight, in every order

    @Test
    fun `a write committed before the deletion does not keep the word in memory`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        // The word is on disk, but the keyboard has not been told that its write is over.
        store.holdReturns = true
        keyboard.learnWord("maeche")
        store.holdReturns = false
        assertEquals(setOf("maeche"), stored())

        PersonalDictionary.forget(store, "maeche")
        assertFalse(keyboard.isLearned("maeche"))
        store.releaseReturn()

        assertFalse(keyboard.isLearned("maeche"))
        assertEquals(emptySet<String>(), stored())
    }

    @Test
    fun `a write queued before the deletion and run before it`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        keyboard.learnWord("maeche")
        val deletion = launch { PersonalDictionary.forget(store, "maeche") }

        store.releaseCommit(0)
        store.releaseCommit(1)
        deletion.join()

        assertFalse(keyboard.isLearned("maeche"))
        assertFalse("maeche" in stored().orEmpty())
    }

    @Test
    fun `a write queued before the deletion and run after it does not bring the word back`() = runTest(dispatcher) {
        store("grokbot")
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        keyboard.learnWord("maeche")
        val deletion = launch { PersonalDictionary.forget(store, "maeche") }

        store.releaseCommit(1)
        deletion.join()
        store.releaseCommit(0)

        assertEquals(setOf("grokbot"), stored())
        assertEquals(setOf("grokbot"), keyboard.learnedWords.value)
        keyboard.type("maeche", 1)
        assertFalse("its count started over", keyboard.isLearned("maeche"))
    }

    @Test
    fun `a second dictionary's late write does not bring the word back`() = runTest(dispatcher) {
        store("maeche", "grokbot")
        val first = PersonalDictionary(store, scope)
        store.edit { it[PreferenceKeys.PERSONAL_DICTIONARY] = setOf("grokbot") }
        val second = PersonalDictionary(store, scope)
        store.holdCommits = true
        second.learnWord("maeche")
        val deletion = launch { PersonalDictionary.forget(store, "maeche") }

        store.releaseCommit(1)
        deletion.join()
        store.releaseCommit(0)

        assertEquals(setOf("grokbot"), stored())
        assertEquals(setOf("grokbot"), first.learnedWords.value)
        assertEquals(setOf("grokbot"), second.learnedWords.value)
    }

    @Test
    fun `a word learned again after its deletion is kept, even with the old write still in flight`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        keyboard.learnWord("maeche")
        val deletion = launch { PersonalDictionary.forget(store, "maeche") }
        keyboard.learnWord("maeche")

        store.releaseCommit(0)
        store.releaseCommit(1)
        store.releaseCommit(2)
        deletion.join()

        assertEquals(setOf("maeche"), stored())
        assertTrue(keyboard.isLearned("maeche"))
    }

    @Test
    fun `a write in flight does not survive the reset`() = runTest(dispatcher) {
        store("grokbot")
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        keyboard.learnWord("maeche")
        val reset = launch { PersonalDictionary.clear(store) }

        store.releaseCommit(1)
        reset.join()
        store.releaseCommit(0)

        assertTrue(stored().isNullOrEmpty())
        assertTrue(keyboard.learnedWords.value.isEmpty())
    }

    // Typed or kept while the deletion is on its way (review of #608)

    @Test
    fun `one use during the deletion does not learn the word again`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        keyboard.type("maeche", 2)
        store.holdCommits = true
        val deletion = launch { PersonalDictionary.forget(store, "maeche") }
        keyboard.type("maeche", 1)

        store.releaseAll()
        deletion.join()

        assertEquals(emptySet<String>(), stored())
        assertFalse(keyboard.isLearned("maeche"))
    }

    @Test
    fun `one use during the deletion does not learn the word again, its first write still in flight`() = runTest(dispatcher) {
        store("grokbot")
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        keyboard.type("maeche", 2)
        val deletion = launch { PersonalDictionary.forget(store, "maeche") }
        keyboard.type("maeche", 1)

        store.releaseAll()
        deletion.join()

        assertEquals(setOf("grokbot"), stored())
        assertEquals(setOf("grokbot"), keyboard.learnedWords.value)
        keyboard.type("maeche", 1)
        store.releaseAll()
        assertTrue("typed twice since the deletion", keyboard.isLearned("maeche"))
    }

    @Test
    fun `a word on disk kept during its deletion stays learned`() = runTest(dispatcher) {
        store("maeche", "grokbot")
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        val deletion = launch { PersonalDictionary.forget(store, "maeche") }
        keyboard.learnWord("maeche")

        store.releaseAll()
        deletion.join()

        assertEquals(setOf("maeche", "grokbot"), stored())
        assertTrue(keyboard.isLearned("maeche"))
        assertTrue(PersonalDictionary(store, scope).isLearned("maeche"))
    }

    @Test
    fun `a word on disk kept during the reset stays learned, alone`() = runTest(dispatcher) {
        store("maeche", "grokbot")
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        val reset = launch { PersonalDictionary.clear(store) }
        keyboard.learnWord("maeche")

        store.releaseAll()
        reset.join()

        assertEquals(setOf("maeche"), stored())
        assertEquals(setOf("maeche"), keyboard.learnedWords.value)
    }

    @Test
    fun `a word kept during its deletion and deleted again is gone`() = runTest(dispatcher) {
        store("maeche", "grokbot")
        val keyboard = PersonalDictionary(store, scope)
        store.holdCommits = true
        val first = launch { PersonalDictionary.forget(store, "maeche") }
        keyboard.learnWord("maeche")
        val second = launch { PersonalDictionary.forget(store, "maeche") }

        store.releaseAll()
        first.join()
        second.join()

        assertEquals(setOf("grokbot"), stored())
        assertEquals(setOf("grokbot"), keyboard.learnedWords.value)
    }

    @Test
    fun `a reset with nothing learned starts the counts over`() = runTest(dispatcher) {
        val keyboard = PersonalDictionary(store, scope)
        keyboard.type("maeche", 1)

        PersonalDictionary.clear(store)
        keyboard.type("maeche", 1)

        assertFalse(keyboard.isLearned("maeche"))
        assertNull(stored())
        keyboard.type("maeche", 1)
        assertTrue(keyboard.isLearned("maeche"))
    }
}

/**
 * A DataStore whose writes wait for the test, before they are committed ([holdCommits]) or before
 * the writer hears back ([holdReturns]). As the real one, a write that changes nothing emits nothing.
 */
private class HeldDataStore : DataStore<Preferences> {
    val state = MutableStateFlow(emptyPreferences())
    override val data: Flow<Preferences> = state

    var holdCommits = false
    var holdReturns = false
    private val commits = mutableListOf<CompletableDeferred<Unit>>()
    private val returns = mutableListOf<CompletableDeferred<Unit>>()

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences {
        if (holdCommits) CompletableDeferred<Unit>().also { commits += it }.await()
        val updated = transform(state.value)
        val hold = holdReturns
        state.value = updated
        if (hold) CompletableDeferred<Unit>().also { returns += it }.await()
        return updated
    }

    /** Lets the [index]-th held write commit, in the order the writes were asked for. */
    fun releaseCommit(index: Int) {
        commits[index].complete(Unit)
    }

    /** Lets every held write commit, in the order they were asked for, as the real store does. */
    fun releaseAll() = commits.toList().forEach { it.complete(Unit) }

    fun releaseReturn() = returns.forEach { it.complete(Unit) }
}
