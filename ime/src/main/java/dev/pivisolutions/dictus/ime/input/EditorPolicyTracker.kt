package dev.pivisolutions.dictus.ime.input

import android.text.InputType

/**
 * Decides the editor policy across the input restarts of one field (#441, iOS #1004, #1127).
 *
 * A host that changes its field's input type while it has focus (`TextView.setInputType`)
 * restarts the input: the keyboard gets `onStartInput(restarting = true)` with the new flags.
 * iOS saw hosts turn autocorrection off mid-field, WhatsApp after an @ mention and Discord
 * after a paste, and the keyboard followed until it reappeared. iOS 2.1 keeps the focus
 * policy for such a switch, as Apple's keyboard does: a field that was prose at focus and
 * keeps its class and variation is still prose.
 *
 * Kept only while [keepFocusPolicy] is on (off by default). Off, every reading is taken as it
 * comes, as before #441. Still off whatever the switch: a field without suggestions from
 * focus, a switch to a password, address or search variation, or to another class.
 */
class EditorPolicyTracker {

    /** The last reading taken in this field; the focus reading until the host changes it. */
    private var baseline: Reading? = null

    var keepFocusPolicy = false

    data class Resolution(val policy: EditorSessionPolicy, val decision: Decision)

    enum class Decision {
        /** The field's focus reading, taken as it is. */
        FOCUS,

        /** A restart taken as the field's new policy. */
        ADOPTED,

        /** A restart that only turned suggestions off, ignored. */
        KEPT,
    }

    private data class Reading(val inputType: Int, val packageName: String?, val fieldId: Int)

    fun resolve(
        inputType: Int,
        imeOptions: Int,
        restarting: Boolean,
        packageName: String?,
        fieldId: Int,
    ): Resolution {
        val reading = Reading(inputType, packageName, fieldId)
        val previous = baseline
        val sameField = restarting && previous != null &&
            previous.packageName == packageName && previous.fieldId == fieldId
        if (sameField && keepFocusPolicy && isMidFieldDowngrade(previous!!.inputType, inputType)) {
            // Learning follows the new reading: an incognito switch is honoured whatever happens.
            return Resolution(EditorEligibilityPolicy.resolve(previous.inputType, imeOptions), Decision.KEPT)
        }
        baseline = reading
        return Resolution(
            EditorEligibilityPolicy.resolve(inputType, imeOptions),
            if (sameField) Decision.ADOPTED else Decision.FOCUS,
        )
    }

    /** The editor is gone: the next reading is a focus reading. */
    fun reset() {
        baseline = null
    }

    companion object {
        private const val CLASS_AND_VARIATION = InputType.TYPE_MASK_CLASS or InputType.TYPE_MASK_VARIATION

        /**
         * The field turned suggestions off and kept its class and variation, so it did not
         * become a password, address, search or number field. Other flags may change with it,
         * as iOS lets spell checking switch off with autocorrection.
         */
        fun isMidFieldDowngrade(baseline: Int, reading: Int): Boolean =
            EditorEligibilityPolicy.resolve(baseline, 0).suggestionEligible &&
                !EditorEligibilityPolicy.resolve(reading, 0).suggestionEligible &&
                baseline and CLASS_AND_VARIATION == reading and CLASS_AND_VARIATION
    }
}
