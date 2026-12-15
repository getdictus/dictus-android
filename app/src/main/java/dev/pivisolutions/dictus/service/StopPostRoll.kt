package dev.pivisolutions.dictus.service

/**
 * When a stopped capture has kept enough audio after the stop tap (#516).
 *
 * WHY: the user taps ✓ while still saying the last word. Stopping the recorder at the tap cut that
 * word, and the engines drop a word once its last 125 to 150 ms are missing. Like iOS
 * (getdictus/dictus-ios#1085), the capture keeps reading until a chunk read at least
 * [KEEP_AFTER_TAP_MS] after the tap is in, then stops and keeps the chunk still in flight too.
 */
internal object StopPostRoll {
    /** Audio kept after the stop tap, at least. */
    const val KEEP_AFTER_TAP_MS = 300L

    /** Past the deadline, give up waiting for a read that does not come (iOS parity). */
    const val GIVE_UP_AFTER_DEADLINE_MS = 400L

    /** How often the waiting stop checks the read loop. */
    const val POLL_MS = 10L

    enum class End(val logName: String) {
        /** A chunk read at least [KEEP_AFTER_TAP_MS] after the tap is in. */
        DEADLINE("deadline"),

        /** No read came [GIVE_UP_AFTER_DEADLINE_MS] past the deadline. */
        TIMEOUT("timeout"),

        /** The read loop had already ended (the recorder failed or lost the input): nothing to wait for. */
        INPUT_STOPPED("inputStopped"),

        /** A cancel took the capture during the wait: it keeps nothing. */
        ABANDONED("abandoned"),
    }

    /**
     * @param lastReadAtMs when the most recent chunk read returned, on the same clock as [tapAtMs].
     * @return how the wait ends now, or null to keep waiting.
     */
    fun end(nowMs: Long, tapAtMs: Long, lastReadAtMs: Long, readLoopEnded: Boolean, abandoned: Boolean): End? {
        val deadline = tapAtMs + KEEP_AFTER_TAP_MS
        return when {
            abandoned -> End.ABANDONED
            readLoopEnded -> End.INPUT_STOPPED
            lastReadAtMs >= deadline -> End.DEADLINE
            nowMs >= deadline + GIVE_UP_AFTER_DEADLINE_MS -> End.TIMEOUT
            else -> null
        }
    }
}
