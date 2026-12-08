package dev.pivisolutions.dictus.core.releasenotes

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys

/**
 * What's new: after an update, the new version's release notes ([ReleaseNotes]), shown once, at
 * the first launch that can show them (#442). Réglages reopens them at any time. Port of iOS
 * `WhatsNew.swift` (getdictus/dictus-ios develop d526f3bf, DictusCore/Sources/DictusCore/WhatsNew.swift).
 *
 * HOW AN UPDATE IS TOLD FROM A NEW INSTALL: [PreferenceKeys.LAST_VERSION_SEEN] holds the last
 * version whose notes the user is up to date with. Installs from before #442 do not have it, so
 * an absent key alone cannot say "new install". The other fact is
 * [PreferenceKeys.HAS_COMPLETED_ONBOARDING]: an existing user set it long ago, a new install has
 * not. So a launch that has NOT completed onboarding records the running version straight away
 * ([recordLaunch]), and its onboarding is never followed by What's new. An install that HAS
 * completed onboarding and is behind the running version is shown the notes instead, and the key
 * is written once they are on screen ([recordSeen]).
 *
 * A version without a `ReleaseNotes/<version>` folder is recorded at launch and shows nothing.
 */
object WhatsNew {

    // --- The rule ---

    /**
     * Whether the running version's What's new is due.
     *
     * @param lastVersionSeen [PreferenceKeys.LAST_VERSION_SEEN], null when absent.
     * @param onboardingCompleted [PreferenceKeys.HAS_COMPLETED_ONBOARDING]. False means a new
     *   install, or one still in its onboarding.
     * @param currentVersion the running app's version, as [notesVersion] gives it.
     */
    fun isDue(lastVersionSeen: String?, onboardingCompleted: Boolean, currentVersion: String): Boolean =
        onboardingCompleted && isOlder(lastVersionSeen, than = currentVersion)

    /**
     * Whether What's new may take the screen now, when it is due.
     *
     * @param displayIsFree nothing else owns the screen: the tabs are up, no dictation.
     * @param activationOpenedByIntent this activation came from an intent that asks for a screen
     *   of its own (the keyboard's Models or microphone request, a shared audio), the Android
     *   counterpart of iOS's URL.
     *
     * WHY SUCH AN INTENT DEFERS IT: What's new would cover the screen the user asked for, and be
     * recorded as seen on the way. It waits for the next activation instead.
     */
    fun mayAppear(displayIsFree: Boolean, activationOpenedByIntent: Boolean): Boolean =
        displayIsFree && !activationOpenedByIntent

    /**
     * The value to write once the user is up to date: the later of what was stored and the
     * running version. It never goes down, so a rollback to an older build cannot make an old
     * What's new due again.
     */
    fun recordedVersion(lastVersionSeen: String?, currentVersion: String): String =
        if (lastVersionSeen != null && isOlder(currentVersion, than = lastVersionSeen)) lastVersionSeen else currentVersion

    /**
     * Whether [version] is older than [than], comparing numbers part by part (« 1.10.0 » is newer
     * than « 1.9.0 »). A missing version is older than any: every install from before the key.
     */
    fun isOlder(version: String?, than: String): Boolean {
        if (version == null) return true
        val parts = version.split('.')
        val otherParts = than.split('.')
        for (i in 0 until minOf(parts.size, otherParts.size)) {
            val compared = compareParts(parts[i], otherParts[i])
            if (compared != 0) return compared < 0
        }
        return parts.size < otherParts.size
    }

    /** One part of a version: by number when both are numbers, as text otherwise. */
    private fun compareParts(part: String, other: String): Int {
        val number = part.toLongOrNull()
        val otherNumber = other.toLongOrNull()
        return if (number != null && otherNumber != null) number.compareTo(otherNumber) else part.compareTo(other)
    }

    /**
     * The version whose notes a build shows, from its `versionName`: the release it is or leads
     * to, without what follows the numbers. `1.6.0` and `1.6.0-beta.2` read `1.6.0`; a dev build
     * `1.5.0-248-g6eba0f6a` reads `1.5.0`, which has no notes. « 0 » when the name has no number,
     * never a placeholder that would sort above every version.
     */
    fun notesVersion(versionName: String): String =
        Regex("""^\d+(\.\d+)*""").find(versionName)?.value ?: "0"

    /**
     * Whether What's new exists in this build (#442): the debug switch
     * [PreferenceKeys.DEBUG_WHATS_NEW_VISIBLE], in a debuggable build. Off, nothing below may be
     * called: no sheet, no row, and no key written.
     */
    fun visible(prefs: Preferences, debuggable: Boolean): Boolean =
        debuggable && prefs[PreferenceKeys.DEBUG_WHATS_NEW_VISIBLE] == true

    // --- Persistence ---

    /** Whether What's new is due for this install, read from the preferences. */
    fun isDue(prefs: Preferences, currentVersion: String): Boolean = isDue(
        lastVersionSeen = prefs[PreferenceKeys.LAST_VERSION_SEEN],
        onboardingCompleted = prefs[PreferenceKeys.HAS_COMPLETED_ONBOARDING] == true,
        currentVersion = currentVersion,
    )

    /**
     * Called once per launch, before anything asks whether What's new is due. Records the user as
     * up to date unless What's new is due and has notes to show, which is what keeps a new install
     * from ever seeing it. A due What's new is recorded when it appears ([recordSeen]) instead, so
     * a launch that cannot show it (a dictation from the keyboard) leaves it for the next.
     *
     * @param hasNotes the running version has release notes. A version without any is recorded
     *   here and shows nothing, so nothing stays due.
     */
    suspend fun recordLaunch(dataStore: DataStore<Preferences>, hasNotes: Boolean, currentVersion: String) {
        dataStore.edit { prefs ->
            if (!isDue(prefs, currentVersion) || !hasNotes) {
                prefs[PreferenceKeys.LAST_VERSION_SEEN] = recordedVersion(prefs[PreferenceKeys.LAST_VERSION_SEEN], currentVersion)
            }
        }
    }

    /**
     * Records What's new as seen: written when it appears, so it is shown once even if the app is
     * closed right away.
     */
    suspend fun recordSeen(dataStore: DataStore<Preferences>, currentVersion: String) {
        dataStore.edit { prefs ->
            prefs[PreferenceKeys.LAST_VERSION_SEEN] = recordedVersion(prefs[PreferenceKeys.LAST_VERSION_SEEN], currentVersion)
        }
    }
}
