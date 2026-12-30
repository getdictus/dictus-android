package dev.pivisolutions.dictus.ime

import android.app.Application
import android.os.Looper
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.test.core.app.ApplicationProvider
import dagger.hilt.internal.GeneratedComponent
import dagger.hilt.internal.GeneratedComponentManager
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.voicenotes.KeyboardVoiceNoteStore
import dev.pivisolutions.dictus.ime.di.DictusImeEntryPoint
import dev.pivisolutions.dictus.ime.suggestion.NativeTrieHandle
import dev.pivisolutions.dictus.ime.suggestion.NativeTrieSuggestionEngine
import dev.pivisolutions.dictus.trie.TrieCorrection
import java.io.File
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config

/**
 * The words the keyboard service hands to the bilingual language window (#433), typed key by key
 * into a real field on a French keyboard. Only the dictionaries are small tables, not the tries.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = BilingualWordCaptureTest.TestApplication::class)
class BilingualWordCaptureTest {

    private val dataStore get() = ApplicationProvider.getApplicationContext<TestApplication>().store
    private lateinit var field: EditText
    private lateinit var controller: ServiceController<DictusImeService>
    private lateinit var service: DictusImeService
    private lateinit var engine: NativeTrieSuggestionEngine

    /** The words looked up in either dictionary, in order. */
    private val read = mutableListOf<String>()

    @Before
    fun setUp() {
        controller = Robolectric.buildService(DictusImeService::class.java)
        service = controller.get()
        engine = NativeTrieSuggestionEngine(
            dataStore, MainScope(),
            { asset, _ ->
                if (asset == "en_spellcheck.dict") {
                    Table(mapOf("see" to -3.52, "you" to -2.04, "judge" to -6.62), "judge")
                } else {
                    Table(mapOf("juste" to -4.07), "juste")
                }
            },
            Dispatchers.Unconfined,
        )
        DictusImeService::class.java.getDeclaredField("dictionaryEngine\$delegate")
            .apply { isAccessible = true }
            .set(service, lazyOf(engine))
        set(suggestions = true, autocorrect = true)
        controller.create()
        idle()
        openField()
        assertTrue("the partner dictionary is open", engine.activation.value?.partner != null)
    }

    @After
    fun tearDown() {
        controller.destroy()
    }

    @Test
    fun `words typed with suggestions and autocorrect off are not voted when autocorrect comes back`() {
        set(suggestions = false, autocorrect = false)
        type("see you ".repeat(100))
        set(suggestions = false, autocorrect = true)
        openField()
        type("jusge")
        assertEquals(emptyList<String>(), read.filter { it == "see" || it == "you" })
        assertEquals("juste", engine.suggestionResults.value.primaryCorrection)
    }

    @Test
    fun `nor when suggestions come back`() {
        set(suggestions = false, autocorrect = false)
        type("see you ".repeat(100))
        set(suggestions = true, autocorrect = false)
        openField()
        type("jusge")
        assertEquals(emptyList<String>(), read.filter { it == "see" || it == "you" })
        assertEquals("juste", engine.suggestionResults.value.primaryCorrection)
    }

    /** The space after `you` leaves it pending: its vote is read by the next lookup, which never came. */
    @Test
    fun `a word still pending when both go off is dropped`() {
        type("see you ")
        set(suggestions = false, autocorrect = true)
        set(suggestions = false, autocorrect = false)
        read.clear()
        set(suggestions = true, autocorrect = false)
        openField()
        type("jusge")
        assertEquals(emptyList<String>(), read.filter { it == "you" })
        assertEquals("juste", engine.suggestionResults.value.primaryCorrection)
    }

    @Test
    fun `with suggestions alone, English words still turn the window`() {
        set(suggestions = true, autocorrect = false)
        type("see you ")
        openField()
        type("jusge")
        assertEquals("judge", engine.suggestionResults.value.primaryCorrection)
    }

    @Test
    fun `with autocorrect alone, English words still turn the window`() {
        set(suggestions = false, autocorrect = true)
        type("see you ")
        openField()
        type("jusge")
        assertEquals("judge", engine.suggestionResults.value.primaryCorrection)
    }

    /** An empty field: the sentence rules read the words before the cursor, not only the window. */
    private fun openField() {
        field = EditText(ApplicationProvider.getApplicationContext()).apply { inputType = InputType.TYPE_CLASS_TEXT }
        val info = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT
            packageName = "test"
            initialSelStart = 0
            initialSelEnd = 0
        }
        val connection = checkNotNull(field.onCreateInputConnection(EditorInfo()))
        service.onCreateInputMethodInterface().startInput(connection, info)
        idle()
    }

    private fun set(suggestions: Boolean, autocorrect: Boolean) {
        runBlocking {
            dataStore.edit {
                it[PreferenceKeys.KEYBOARD_LANGUAGE] = "fr"
                it[PreferenceKeys.SUGGESTIONS_ENABLED] = suggestions
                it[PreferenceKeys.AUTOCORRECT_ENABLED] = autocorrect
            }
        }
        idle()
    }

    /** One key at a time, each followed by the field's selection update. */
    private fun type(text: String) {
        for (key in text) {
            val before = field.selectionEnd
            service.commitText(key.toString())
            val after = field.selectionEnd
            service.onUpdateSelection(before, before, after, after, -1, -1)
            idle()
        }
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private inner class Table(private val words: Map<String, Double>, private val fix: String) : NativeTrieHandle {
        private val top = 1_000_000L
        private fun stored(word: String) =
            words[word]?.let { ((1 + it / ln(1.0 + top)) * 65535).roundToInt() } ?: 0

        override fun wordExists(word: String) = word in words
        override fun frequency(word: String): Int {
            read += word
            return stored(word)
        }
        override fun maxFrequency() = top
        override fun complete(prefix: String, maxResults: Int): List<String> = emptyList()
        override fun correctionCandidates(word: String, maxEditDistance: Float, maxResults: Int) =
            if (word == "jusge") listOf(TrieCorrection(fix, 0.4f, stored(fix))) else emptyList()
        override fun close() = Unit
    }

    /** Stands for the Hilt component of the app: the settings and the shared voice notes. */
    class TestApplication : Application(), GeneratedComponentManager<Any> {
        val store = object : DataStore<Preferences> {
            override val data = MutableStateFlow(emptyPreferences())
            override suspend fun updateData(transform: suspend (Preferences) -> Preferences) =
                transform(data.value).also { data.value = it }
        }

        private val component = object : DictusImeEntryPoint, GeneratedComponent {
            override fun dataStore(): DataStore<Preferences> = store
            override fun keyboardVoiceNotes() = KeyboardVoiceNoteStore(File(cacheDir, "notes"))
        }

        override fun generatedComponent(): Any = component
    }
}
