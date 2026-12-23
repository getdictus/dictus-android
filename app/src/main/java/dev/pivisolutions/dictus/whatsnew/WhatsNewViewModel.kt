package dev.pivisolutions.dictus.whatsnew

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.pivisolutions.dictus.BuildConfig
import dev.pivisolutions.dictus.core.releasenotes.ReleaseNotes
import dev.pivisolutions.dictus.core.releasenotes.WhatsNew
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * What's new in the app (#442): the launch's record, the sheet after an update, and the notes of
 * the « Nouveautés » row. The rule is [WhatsNew] in :core; this holds the app's state around it.
 */
@HiltViewModel
class WhatsNewViewModel @Inject constructor(
    private val dataStore: DataStore<Preferences>,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    /** The version whose notes this build shows, e.g. `1.6.0` (see [WhatsNew.notesVersion]). */
    private val version = WhatsNew.notesVersion(BuildConfig.VERSION_NAME)

    private val _sheet = MutableStateFlow<ReleaseNotes?>(null)

    /** The notes the sheet shows, null when it is not up. */
    val sheet: StateFlow<ReleaseNotes?> = _sheet.asStateFlow()

    /** Whether the sheet now up has been recorded as seen. */
    private var sheetRecorded = false

    /**
     * The launch's record ([WhatsNew.recordLaunch]), before anything asks whether What's new is
     * due. Once per activity's view model, as iOS does it once per process: a second record finds
     * the same state and writes the same value.
     */
    private val launchRecord: Job = viewModelScope.launch {
        // English is every version's fallback file: it says whether the version has notes at all.
        val hasNotes = notes(language = null) != null
        WhatsNew.recordLaunch(dataStore, hasNotes = hasNotes, currentVersion = version)
        Timber.d("WhatsNew: launch recorded, version=%s hasNotes=%b", version, hasNotes)
    }

    /**
     * The running version's notes in [language], from the APK's assets, null when it has none.
     * The files are a few kilobytes, read on each call.
     */
    fun notes(language: String?): ReleaseNotes? = ReleaseNotes.load(version, language) { path ->
        runCatching { context.assets.open("ReleaseNotes/$path").bufferedReader().use { it.readText() } }.getOrNull()
    }

    /**
     * Raises the sheet if What's new is due and [mayAppear] ([WhatsNew.mayAppear]): called when the
     * app comes to the front.
     */
    fun presentIfDue(mayAppear: Boolean, language: String) {
        if (_sheet.value != null || !mayAppear) return
        viewModelScope.launch {
            launchRecord.join()
            if (!WhatsNew.isDue(dataStore.data.first(), version)) return@launch
            val notes = notes(language) ?: return@launch
            sheetRecorded = false
            _sheet.value = notes
        }
    }

    /** The sheet is on screen with the app in front: recorded once, so it never comes back. */
    fun sheetShown() {
        if (sheetRecorded) return
        sheetRecorded = true
        viewModelScope.launch {
            WhatsNew.recordSeen(dataStore, currentVersion = version)
            Timber.d("WhatsNew: shown, version=%s highlights=%d", version, _sheet.value?.highlights?.size ?: 0)
        }
    }

    /** Continuer, or the sheet dragged down. */
    fun sheetFinished() {
        _sheet.value = null
    }
}
