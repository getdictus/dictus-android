package dev.pivisolutions.dictus.ime.model

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import dev.pivisolutions.dictus.ime.input.AutoCapSignal

/**
 * The shift of the letters page, and which letter its capital goes to (#614).
 *
 * A one-shot shift, automatic or tapped, serves one letter: the first whose finger lands. It is taken
 * at touch-down, from [state] and not from the keys as drawn, which follow [state] a few frames
 * later. The next finger gets a lower-case letter even when it lands before the first lifts or
 * before the keys are redrawn. A finger that ends up typing nothing hands the capital on, to the
 * next finger already down or else to the next one to land.
 *
 * iOS gets there by typing the pending letter as the next finger lands, before it reads that
 * finger's key (`KeyboardView.touchesBegan`). Here a letter goes in when its finger lifts.
 *
 * Shift stays on, and the keys in capitals, until the letter is typed. Caps lock and a field all in
 * capitals serve every finger. Main thread only.
 *
 * @param latestSignal the service's last autocapitalization decision, which may not be composed yet.
 */
class LetterShift(private val latestSignal: () -> AutoCapSignal? = { null }) {
    var state by mutableStateOf(ShiftState())
        private set

    /** A finger down on a letter. */
    class Landing internal constructor(shifted: Boolean) {
        /** Whether it types a capital. Changes only when the finger before it hands its own on. */
        var shifted by mutableStateOf(shifted)
            internal set
    }

    private var appliedSignal: AutoCapSignal? = null
    private var holder: Landing? = null
    private val waiting = ArrayDeque<Landing>()
    private var typing: Landing? = null

    /** Whether the letter being typed is a capital: its finger's, or shift as it is when no finger landed for it. */
    val typesCapital: Boolean get() = typing?.shifted ?: state.isShifted

    /** Applies the service's last decision once, whichever comes first: its composition or a finger. */
    fun applySignal() {
        val signal = latestSignal() ?: return
        if (signal == appliedSignal) return
        appliedSignal = signal
        state = state.afterAutoCapCheck(signal.shouldCapitalize, signal.everyLetter)
    }

    fun land(): Landing {
        applySignal()
        val taken = state.isOneShot && holder != null
        val landing = Landing(shifted = state.isShifted && !taken)
        if (taken) waiting += landing else if (state.isOneShot) holder = landing
        return landing
    }

    /**
     * Runs [commit], which writes the letter of [landing], then drops a one-shot shift. A tapped shift
     * that belongs to another finger stays for it. [landing] is null for a letter no finger landed for.
     */
    fun type(landing: Landing?, commit: () -> Unit) {
        typing = landing
        try {
            commit()
        } finally {
            typing = null
        }
        val tookCapital = landing == null || landing === holder
        if (tookCapital || !state.isManual) state = state.afterLetterTyped()
        if (tookCapital) release() else waiting.remove(landing)
    }

    /** The finger of [landing] is gone. If it typed nothing, its capital goes to the next finger. */
    fun end(landing: Landing) {
        if (!waiting.remove(landing) && landing === holder) {
            holder = waiting.removeFirstOrNull()?.takeIf { state.isOneShot }?.also { it.shifted = true }
        }
    }

    /** A tap on shift is a new choice: it owes nothing to the fingers already down. */
    fun onShiftTap(isDoubleTap: Boolean) {
        release()
        state = state.afterShiftTap(isDoubleTap)
    }

    /** The page changed under a shift state of its own (#286). */
    fun restore(shiftState: ShiftState) {
        release()
        state = shiftState
    }

    private fun release() {
        holder = null
        waiting.clear()
    }
}

/** The [LetterShift] of the keyboard; null outside it, where a key types as it is drawn. */
val LocalLetterShift = staticCompositionLocalOf<LetterShift?> { null }
