package dev.pivisolutions.dictus.core.releasenotes

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.mutablePreferencesOf
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Who sees What's new: once per version, never on a new install (#442). The tests of iOS
 * `WhatsNewTests.swift` (dictus-ios develop d526f3bf), on a DataStore of their own.
 */
class WhatsNewTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private lateinit var dataStore: DataStore<Preferences>

    @Before
    fun setUp() {
        dataStore = PreferenceDataStoreFactory.create(scope = scope) { File(folder.root, "prefs.preferences_pb") }
    }

    @After
    fun tearDown() {
        scope.cancel()
    }

    private fun lastVersionSeen(): String? = runBlocking { dataStore.data.first()[PreferenceKeys.LAST_VERSION_SEEN] }

    private fun set(onboarded: Boolean? = null, lastVersionSeen: String? = null) = runBlocking {
        dataStore.edit { prefs ->
            onboarded?.let { prefs[PreferenceKeys.HAS_COMPLETED_ONBOARDING] = it }
            lastVersionSeen?.let { prefs[PreferenceKeys.LAST_VERSION_SEEN] = it }
        }
    }

    /** One launch of [version]: the launch's record, then whether What's new comes up. */
    private fun launch(version: String, hasNotes: Boolean = true): Boolean = runBlocking {
        WhatsNew.recordLaunch(dataStore, hasNotes = hasNotes, currentVersion = version)
        hasNotes && WhatsNew.isDue(dataStore.data.first(), currentVersion = version)
    }

    // --- Once per version ---

    @Test
    fun `an update shows the notes once then never again`() {
        set(onboarded = true, lastVersionSeen = "1.5.0")

        assertTrue(launch("1.6.0"))
        // A launch that could not show them (a dictation from the keyboard) leaves them due.
        assertTrue(launch("1.6.0"))
        assertEquals("1.5.0", lastVersionSeen())

        // They appear.
        runBlocking { WhatsNew.recordSeen(dataStore, currentVersion = "1.6.0") }
        assertEquals("1.6.0", lastVersionSeen())
        assertFalse(launch("1.6.0"))
        assertFalse(launch("1.6.0"))

        // The next version with notes is shown once in its turn.
        assertTrue(launch("1.7.0"))
    }

    // --- Never on a new install ---

    @Test
    fun `a new install never sees the notes of the version it installed`() {
        // First launch, before onboarding: recorded at once.
        assertFalse(launch("1.6.0"))
        assertEquals("1.6.0", lastVersionSeen())

        // Onboarding completes, then the next launches.
        set(onboarded = true)
        assertFalse(launch("1.6.0"))
        assertFalse(launch("1.6.0"))

        // Its first update is an update like any other.
        assertTrue(launch("1.7.0"))
    }

    @Test
    fun `an install still in its onboarding is never due`() {
        assertFalse(WhatsNew.isDue(lastVersionSeen = null, onboardingCompleted = false, currentVersion = "1.6.0"))
        assertFalse(WhatsNew.isDue(lastVersionSeen = "1.5.0", onboardingCompleted = false, currentVersion = "1.6.0"))
    }

    // --- Installs from before the key ---

    @Test
    fun `an install from before the key sees the first version with notes`() {
        // Onboarded on 1.5.0, before #442: no key at all.
        set(onboarded = true)
        assertTrue(launch("1.6.0"))
        assertEquals(null, lastVersionSeen())
    }

    @Test
    fun `a version without notes shows nothing and is recorded at launch`() {
        // A dev build (`1.5.0-248-g…` reads 1.5.0) or any version without a folder.
        set(onboarded = true)
        assertFalse(launch("1.5.0", hasNotes = false))
        assertEquals("1.5.0", lastVersionSeen())
        assertFalse(runBlocking { WhatsNew.isDue(dataStore.data.first(), currentVersion = "1.5.0") })

        // What it sees next is a later version's notes.
        assertTrue(launch("1.6.0"))
    }

    // --- When it may take the screen ---

    @Test
    fun `what's new only appears on a free screen and never on an activation opened by an intent`() {
        // An ordinary launch from the icon, the tabs up.
        assertTrue(WhatsNew.mayAppear(displayIsFree = true, activationOpenedByIntent = false))
        // The keyboard's Models or microphone request, a shared audio: their screen wins.
        assertFalse(WhatsNew.mayAppear(displayIsFree = true, activationOpenedByIntent = true))
        // A dictation, or a screen pushed over the tabs.
        assertFalse(WhatsNew.mayAppear(displayIsFree = false, activationOpenedByIntent = false))
    }

    // --- The debug switch ---

    @Test
    fun `what's new exists only with the debug switch in a debuggable build`() {
        val on = mutablePreferencesOf(PreferenceKeys.DEBUG_WHATS_NEW_VISIBLE to true)
        assertTrue(WhatsNew.visible(on, debuggable = true))
        assertFalse(WhatsNew.visible(on, debuggable = false))
        assertFalse(WhatsNew.visible(emptyPreferences(), debuggable = true))
    }

    // --- Versions ---

    @Test
    fun `versions compare by number not by text`() {
        assertTrue(WhatsNew.isOlder("1.9.0", than = "1.10.0"))
        assertFalse(WhatsNew.isOlder("1.10.0", than = "1.9.0"))
        assertTrue(WhatsNew.isOlder("1.5.0", than = "1.6.0"))
        assertFalse(WhatsNew.isOlder("1.6.0", than = "1.6.0"))
        assertTrue(WhatsNew.isOlder(null, than = "0.0.1"))
    }

    @Test
    fun `the recorded version never goes down`() {
        assertEquals("1.6.0", WhatsNew.recordedVersion(lastVersionSeen = null, currentVersion = "1.6.0"))
        assertEquals("1.6.0", WhatsNew.recordedVersion(lastVersionSeen = "1.5.0", currentVersion = "1.6.0"))
        // A rollback to an older build keeps the later version.
        assertEquals("1.7.0", WhatsNew.recordedVersion(lastVersionSeen = "1.7.0", currentVersion = "1.6.0"))
        assertEquals("1.6.10", WhatsNew.recordedVersion(lastVersionSeen = "1.6.10", currentVersion = "1.6.9"))
    }

    @Test
    fun `a build reads the notes of the release it is or leads to`() {
        assertEquals("1.6.0", WhatsNew.notesVersion("1.6.0"))
        assertEquals("1.6.0", WhatsNew.notesVersion("1.6.0-beta.2"))
        assertEquals("1.5.0", WhatsNew.notesVersion("1.5.0-248-g6eba0f6a"))
        assertEquals("1.5.0", WhatsNew.notesVersion("1.5.0-248-g6eba0f6a-dirty"))
        assertEquals("0", WhatsNew.notesVersion("unknown"))
        assertEquals("0", WhatsNew.notesVersion(""))
    }
}
