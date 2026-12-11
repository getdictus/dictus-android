package dev.pivisolutions.dictus.ui.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.edit
import androidx.test.core.app.ApplicationProvider
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.core.premium.ProStatus
import dev.pivisolutions.dictus.ime.language.KeyboardLayout
import dev.pivisolutions.dictus.ime.language.KeyboardLayoutPreference
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.model.ModelCatalog
import dev.pivisolutions.dictus.model.ModelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Unit tests for SettingsViewModel.
 *
 * Uses a fake in-memory DataStore to test DataStore read/write logic
 * without needing a real file system. Robolectric provides an Application
 * context so ModelManager can initialise its models directory.
 *
 * WHY UnconfinedTestDispatcher: SettingsViewModel uses viewModelScope (Dispatchers.Main).
 * We replace Main with UnconfinedTestDispatcher so that coroutines launched by the
 * ViewModel execute eagerly on the same thread, making state changes visible immediately
 * without needing to call advanceUntilIdle() for every assertion.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var fakeDataStore: FakeDataStore
    private lateinit var modelManager: ModelManager
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        fakeDataStore = FakeDataStore()
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        modelManager = ModelManager(context)
        viewModel = SettingsViewModel(fakeDataStore, modelManager, ProStatus(fakeDataStore, debugBuild = true))
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `language defaults to follow keyboard`() = testScope.runTest {
        assertEquals("follow", viewModel.language.value)
    }

    @Test
    fun `setLanguage persists follow keyboard and auto apart`() = testScope.runTest {
        viewModel.setLanguage("auto")
        advanceUntilIdle()
        assertEquals("auto", viewModel.language.value)
        assertEquals("auto", fakeDataStore.data.first()[PreferenceKeys.TRANSCRIPTION_LANGUAGE])

        viewModel.setLanguage("follow")
        advanceUntilIdle()
        assertEquals("follow", viewModel.language.value)
        assertEquals("follow", fakeDataStore.data.first()[PreferenceKeys.TRANSCRIPTION_LANGUAGE])
    }

    @Test
    fun `setLanguage writes fr to DataStore`() = testScope.runTest {
        viewModel.setLanguage("fr")
        advanceUntilIdle()
        assertEquals("fr", viewModel.language.value)
    }

    @Test
    fun `setLanguage persists Spanish and German`() = testScope.runTest {
        viewModel.setLanguage("es")
        advanceUntilIdle()
        assertEquals("es", viewModel.language.value)

        viewModel.setLanguage("de")
        advanceUntilIdle()
        assertEquals("de", viewModel.language.value)
    }

    @Test
    fun `unknown stored language is shown as follow keyboard`() = testScope.runTest {
        viewModel.setLanguage("zz")
        advanceUntilIdle()
        assertEquals("follow", viewModel.language.value)
    }

    @Test
    fun `the Debug Pro override is off by default and flips on and off`() = testScope.runTest {
        assertFalse(viewModel.debugProEntitlementForced.value)

        viewModel.toggleDebugProEntitlementForced()
        advanceUntilIdle()
        assertTrue(viewModel.debugProEntitlementForced.value)
        assertEquals(true, fakeDataStore.data.first()[PreferenceKeys.DEBUG_PRO_ENTITLEMENT_FORCED])

        viewModel.toggleDebugProEntitlementForced()
        advanceUntilIdle()
        assertFalse(viewModel.debugProEntitlementForced.value)
    }

    @Test
    fun `keyboard language defaults to French and survives ViewModel restart`() = testScope.runTest {
        assertEquals("fr", viewModel.keyboardLanguage.value)
        viewModel.setKeyboardLanguage("en")
        advanceUntilIdle()
        assertEquals("en", viewModel.keyboardLanguage.value)

        val restarted = SettingsViewModel(fakeDataStore, modelManager, ProStatus(fakeDataStore, debugBuild = true))
        advanceUntilIdle()
        assertEquals("en", restarted.keyboardLanguage.value)
    }

    @Test
    fun `keyboard language is independent from ASR and keeps each language's layout`() =
        testScope.runTest {
            fakeDataStore.edit {
                it[PreferenceKeys.KEYBOARD_LAYOUT] = "azerty"
                it[PreferenceKeys.HAS_COMPLETED_ONBOARDING] = true
            }
            viewModel.setLanguage("auto")
            viewModel.setKeyboardLanguage("en")
            advanceUntilIdle()

            val preferences = fakeDataStore.data.first()
            assertEquals("auto", viewModel.language.value)
            assertEquals("en", viewModel.keyboardLanguage.value)
            // French, active when the migration ran, keeps the AZERTY it was typing on.
            assertEquals(
                KeyboardLayout.AZERTY,
                KeyboardLayoutPreference.explicitLayout(preferences, SupportedLanguage.FRENCH),
            )
            // English never had a layout, so it brings its own default instead of inheriting AZERTY.
            assertEquals(KeyboardLayout.QWERTY, KeyboardLayoutPreference.activeLayout(preferences))
            assertEquals("qwerty", preferences[PreferenceKeys.KEYBOARD_LAYOUT])
        }

    @Test
    fun `unknown keyboard language resolves to French on AZERTY`() = testScope.runTest {
        fakeDataStore.edit { it[PreferenceKeys.KEYBOARD_LANGUAGE] = "unknown" }
        advanceUntilIdle()
        assertEquals("fr", viewModel.keyboardLanguage.value)
        assertEquals(KeyboardLayout.AZERTY, KeyboardLayoutPreference.activeLayout(fakeDataStore.data.first()))
    }

    /** #486: « Langues actives » hides until its debug switch, and then lists every language. */
    @Test
    fun `active languages row hides until the debug switch and lists each language's layout`() =
        testScope.runTest {
            assertFalse(viewModel.activeLanguagesVisible.value)

            fakeDataStore.edit {
                it[PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE] = true
                it[PreferenceKeys.HAS_COMPLETED_ONBOARDING] = true
                KeyboardLayoutPreference.setLayout(it, KeyboardLayout.AZERTY, SupportedLanguage.ENGLISH)
            }
            advanceUntilIdle()

            assertTrue(viewModel.activeLanguagesVisible.value)
            val options = viewModel.activeLanguageOptions.value
            assertEquals(listOf("fr", "en", "es", "de"), options.map { it.code })
            assertTrue(options.all { it.checked && !it.locked })
            // The layout the language really types on: English's stored AZERTY, German's default.
            assertEquals(
                listOf("AZERTY", "AZERTY", "QWERTY", "QWERTZ"),
                options.map { it.layout },
            )
        }

    @Test
    fun `unchecking active languages keeps the last one and moves the keyboard`() = testScope.runTest {
        fakeDataStore.edit { it[PreferenceKeys.DEBUG_LAYOUT_PICKER_VISIBLE] = true }
        viewModel.setKeyboardLanguage("fr")
        listOf("fr", "en", "es", "de").forEach { viewModel.setKeyboardLanguageActive(it, active = false) }
        advanceUntilIdle()

        val options = viewModel.activeLanguageOptions.value
        assertEquals(listOf("de"), options.filter { it.checked }.map { it.code })
        assertTrue(options.single { it.code == "de" }.locked)
        assertEquals("de", viewModel.keyboardLanguage.value)
    }

    @Test
    fun `activeModel defaults to tiny`() = testScope.runTest {
        assertEquals(ModelCatalog.DEFAULT_KEY, viewModel.activeModel.value)
    }

    @Test
    fun `setActiveModel writes base to DataStore`() = testScope.runTest {
        viewModel.setActiveModel("base")
        advanceUntilIdle()
        assertEquals("base", viewModel.activeModel.value)
    }

    @Test
    fun `autocorrect has a dedicated enabled-by-default persisted preference`() = testScope.runTest {
        assertEquals("autocorrect_enabled", PreferenceKeys.AUTOCORRECT_ENABLED.name)
        assertTrue(viewModel.autocorrectEnabled.value)

        viewModel.toggleAutocorrect()
        advanceUntilIdle()

        assertFalse(viewModel.autocorrectEnabled.value)
        assertTrue(viewModel.suggestionsEnabled.value)
        val restarted = SettingsViewModel(fakeDataStore, modelManager, ProStatus(fakeDataStore, debugBuild = true))
        advanceUntilIdle()
        assertFalse(restarted.autocorrectEnabled.value)
    }

    @Test
    fun `the toolbar paste offer is off by default and persists once switched on`() = testScope.runTest {
        assertEquals("keyboard_paste_offer_enabled", PreferenceKeys.KEYBOARD_PASTE_OFFER_ENABLED.name)
        assertFalse(viewModel.pasteOfferEnabled.value)

        viewModel.togglePasteOffer()
        advanceUntilIdle()

        assertTrue(viewModel.pasteOfferEnabled.value)
        val restarted = SettingsViewModel(fakeDataStore, modelManager, ProStatus(fakeDataStore, debugBuild = true))
        advanceUntilIdle()
        assertTrue(restarted.pasteOfferEnabled.value)
    }

    @Test
    fun `the number row switch is hidden until its debug switch shows it, then off by default`() = testScope.runTest {
        assertEquals("keyboard_number_row", PreferenceKeys.KEYBOARD_NUMBER_ROW.name)
        assertEquals("debug_number_row_visible", PreferenceKeys.DEBUG_NUMBER_ROW_VISIBLE.name)
        assertFalse(viewModel.numberRowSettingVisible.value)
        assertFalse(viewModel.numberRowEnabled.value)

        fakeDataStore.edit { it[PreferenceKeys.DEBUG_NUMBER_ROW_VISIBLE] = true }
        advanceUntilIdle()

        assertTrue(viewModel.numberRowSettingVisible.value)
        assertFalse("off by default, as iOS", viewModel.numberRowEnabled.value)
        viewModel.toggleNumberRow()
        advanceUntilIdle()
        assertTrue(viewModel.numberRowEnabled.value)
        assertEquals(true, fakeDataStore.data.first()[PreferenceKeys.KEYBOARD_NUMBER_ROW])
    }

    @Test
    fun `keeping autocorrect mid-field is off by default and persists once on`() = testScope.runTest {
        assertEquals("keep_autocorrect_mid_field_enabled", PreferenceKeys.KEEP_AUTOCORRECT_MID_FIELD_ENABLED.name)
        assertFalse(viewModel.keepAutocorrectMidFieldEnabled.value)

        viewModel.toggleKeepAutocorrectMidField()
        advanceUntilIdle()

        assertTrue(viewModel.keepAutocorrectMidFieldEnabled.value)
        val restarted = SettingsViewModel(fakeDataStore, modelManager, ProStatus(fakeDataStore, debugBuild = true))
        advanceUntilIdle()
        assertTrue(restarted.keepAutocorrectMidFieldEnabled.value)
    }

    @Test
    fun `the bilingual switch is hidden until its debug switch shows it, then on by default`() = testScope.runTest {
        assertEquals(null, viewModel.bilingualRow.value)

        fakeDataStore.edit { it[PreferenceKeys.DEBUG_BILINGUAL_SETTING_VISIBLE] = true }
        advanceUntilIdle()

        assertEquals(BilingualRowState(offered = true, checked = true), viewModel.bilingualRow.value)
        viewModel.toggleBilingualAutocorrect()
        advanceUntilIdle()
        assertEquals(BilingualRowState(offered = true, checked = false), viewModel.bilingualRow.value)
        assertEquals(false, fakeDataStore.data.first()[PreferenceKeys.KEYBOARD_BILINGUAL_AUTOCORRECT])
    }

    @Test
    fun `on an English keyboard the bilingual switch shows off until turned on, which chooses French`() = testScope.runTest {
        fakeDataStore.edit {
            it[PreferenceKeys.DEBUG_BILINGUAL_SETTING_VISIBLE] = true
            it[PreferenceKeys.KEYBOARD_LANGUAGE] = "en"
        }
        advanceUntilIdle()
        assertEquals(BilingualRowState(offered = true, checked = false), viewModel.bilingualRow.value)

        viewModel.toggleBilingualAutocorrect()
        advanceUntilIdle()

        assertEquals(BilingualRowState(offered = true, checked = true), viewModel.bilingualRow.value)
        assertEquals("fr", fakeDataStore.data.first()[PreferenceKeys.KEYBOARD_PARTNER_LANGUAGE])
    }

    @Test
    fun `on a Spanish keyboard the bilingual switch is off, disabled, and keeps the stored choice`() = testScope.runTest {
        fakeDataStore.edit {
            it[PreferenceKeys.DEBUG_BILINGUAL_SETTING_VISIBLE] = true
            it[PreferenceKeys.KEYBOARD_LANGUAGE] = "es"
        }
        advanceUntilIdle()
        assertEquals(BilingualRowState(offered = false, checked = false), viewModel.bilingualRow.value)

        viewModel.toggleBilingualAutocorrect()
        advanceUntilIdle()

        assertEquals(null, fakeDataStore.data.first()[PreferenceKeys.KEYBOARD_BILINGUAL_AUTOCORRECT])
    }

    @Test
    fun `personal dictionary shortcuts are off by default and persist once on`() = testScope.runTest {
        assertEquals("text_replacements_enabled", PreferenceKeys.TEXT_REPLACEMENTS_ENABLED.name)
        assertFalse(viewModel.textReplacementsEnabled.value)

        viewModel.toggleTextReplacements()
        advanceUntilIdle()

        assertTrue(viewModel.textReplacementsEnabled.value)
        assertTrue(viewModel.autocorrectEnabled.value)
        val restarted = SettingsViewModel(fakeDataStore, modelManager, ProStatus(fakeDataStore, debugBuild = true))
        advanceUntilIdle()
        assertTrue(restarted.textReplacementsEnabled.value)
    }

    @Test
    fun `suggestions toggle does not change autocorrect`() = testScope.runTest {
        viewModel.toggleSuggestions()
        advanceUntilIdle()

        assertFalse(viewModel.suggestionsEnabled.value)
        assertTrue(viewModel.autocorrectEnabled.value)
    }

    @Test
    fun `hapticsEnabled defaults to true`() = testScope.runTest {
        assertTrue(viewModel.hapticsEnabled.value)
    }

    @Test
    fun `toggleHaptics flips hapticsEnabled to false`() = testScope.runTest {
        viewModel.toggleHaptics()
        advanceUntilIdle()
        assertFalse(viewModel.hapticsEnabled.value)
    }

    @Test
    fun `keySoundsEnabled defaults to true`() = testScope.runTest {
        assertTrue(viewModel.keySoundsEnabled.value)
    }

    @Test
    fun `toggleKeySounds flips keySoundsEnabled to false`() = testScope.runTest {
        viewModel.toggleKeySounds()
        advanceUntilIdle()
        assertFalse(viewModel.keySoundsEnabled.value)
    }

    @Test
    fun `soundEnabled defaults to false`() = testScope.runTest {
        assertFalse(viewModel.soundEnabled.value)
    }

    @Test
    fun `toggleSound flips soundEnabled to true`() = testScope.runTest {
        viewModel.toggleSound()
        advanceUntilIdle()
        assertTrue(viewModel.soundEnabled.value)
    }
}

/**
 * Fake in-memory DataStore for testing.
 *
 * Stores preferences in a MutableStateFlow<Preferences> so that flows
 * emit new values when updateData() is called — exactly what the real DataStore does.
 */
class FakeDataStore : DataStore<Preferences> {
    private val _preferences = MutableStateFlow<Preferences>(emptyPreferences())
    override val data: Flow<Preferences> = _preferences

    override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
        val updated = transform(_preferences.value)
        _preferences.value = updated
        return updated
    }
}
