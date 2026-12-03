package dev.pivisolutions.dictus.ime.input

import java.text.Normalizer

/**
 * Minimal editor surface needed by autocorrect.
 *
 * [attemptVerifiedReplacement] is deliberately not called atomic or compare-and-swap: an
 * InputConnection cannot provide either guarantee. An Android implementation must compare a fresh
 * pre-operation snapshot with [AutocorrectReplacement.expectedSnapshot], perform the replacement,
 * verify the post-operation snapshot, and compensate when verification fails. It must report
 * [AutocorrectReplacementOutcome.IndeterminateMutation] whenever it cannot prove either the
 * requested post-state or the unchanged pre-state (including failed compensation).
 */
interface AutocorrectEditor {
    fun snapshot(): AutocorrectEditorSnapshot?

    fun beginBatchEdit(): Boolean

    fun attemptVerifiedReplacement(request: AutocorrectReplacement): AutocorrectReplacementOutcome

    fun endBatchEdit(): Boolean

    /**
     * Replaces the token immediately before the cursor using only cursor-relative operations.
     *
     * WHY a second path at all: [attemptVerifiedReplacement] needs absolute offsets, which only
     * `getExtractedText` supplies, and that method is the host app's to implement. Apps that
     * return nothing from it — a note-taking app was the first found — got no autocorrect at all,
     * silently, while their suggestion bar worked fine.
     *
     * The operations used here are the ones AOSP LatinIME's own correction path uses:
     * `getTextBeforeCursor`, `deleteSurroundingText`, `commitText`. Every InputConnection
     * implements them, so this reaches editors the extracted-text path cannot.
     *
     * It verifies what this API allows — that the text before the cursor ends with [original]
     * beforehand and with [replacement] afterwards — which is less than the offset path proves
     * and is why it stays the fallback rather than the default.
     */
    fun attemptRelativeReplacement(
        original: String,
        replacement: String,
    ): AutocorrectReplacementOutcome = AutocorrectReplacementOutcome.FailedUnchanged

    /**
     * Whether the text before the cursor ends with [expected], read now, or null when it cannot be
     * read. Called once after [endBatchEdit] to settle a relative replacement the batch left
     * indeterminate: an editor that applies a batch only when it ends (Compose, #193) still shows
     * the old text inside it.
     */
    fun tailMatches(expected: String): Boolean? = null

    /**
     * The text before a collapsed cursor, for an editor whose [snapshot] is null, or null.
     *
     * WHY (#460): a Compose text field reports its whole text with `partialEndOffset` set, which
     * [snapshot] refuses, so next-word predictions had no context there and never came. Offsets
     * are the window's, not the document's: [AutocorrectEditorSnapshot.startOffset] is 0.
     */
    fun cursorSnapshot(): AutocorrectEditorSnapshot? = null

    /** Writes [text] at the cursor; false when the editor refused it. */
    fun commitAtCursor(text: String): Boolean = false
}

/**
 * A transient extracted-text snapshot. Selection offsets are relative to [text]. The two document
 * boundary flags let callers distinguish a complete edge from a truncated extraction window.
 */
data class AutocorrectEditorSnapshot(
    val text: String,
    val startOffset: Int,
    val selectionStart: Int,
    val selectionEnd: Int,
    val textStartsAtDocumentStart: Boolean = startOffset == 0,
    val textEndsAtDocumentEnd: Boolean = false,
)

data class AutocorrectReplacement(
    val expectedSnapshot: AutocorrectEditorSnapshot,
    val absoluteStart: Int,
    val absoluteEnd: Int,
    val expectedText: String,
    val replacement: String,
)

sealed interface AutocorrectReplacementOutcome {
    /** The exact requested post-state was observed. */
    data object Applied : AutocorrectReplacementOutcome

    /** A stale precondition was observed and the editor is proven unchanged by this attempt. */
    data object RejectedUnchanged : AutocorrectReplacementOutcome

    /** The attempt failed, but the original state (possibly after compensation) is proven restored. */
    data object FailedUnchanged : AutocorrectReplacementOutcome

    /** The editor may have changed; neither the requested state nor the original state is proven. */
    data object IndeterminateMutation : AutocorrectReplacementOutcome
}

data class AutocorrectUndo(
    /** Exact spelling/code-point representation replaced in the editor. */
    val original: String,
    /** Exact correction inserted in the editor, without its trailing text. */
    val correction: String,
    /**
     * What follows the correction before the cursor: what the correction wrote after the word (a
     * space, a punctuation mark, or nothing, #268), then anything typed since (#276). An undo
     * keeps it in place.
     */
    val trailing: String = " ",
    /** [correction] is the phrase of a personal dictionary shortcut (#424): see [AutocorrectEditorTransaction.apply]. */
    val textReplacement: Boolean = false,
)

enum class AutocorrectBatchCleanup {
    SUCCEEDED,
    FAILED,
}

sealed interface AutocorrectTransactionResult {
    data class Applied(
        val undo: AutocorrectUndo,
        val batchCleanup: AutocorrectBatchCleanup = AutocorrectBatchCleanup.SUCCEEDED,
    ) : AutocorrectTransactionResult

    data class Restored(
        val batchCleanup: AutocorrectBatchCleanup = AutocorrectBatchCleanup.SUCCEEDED,
    ) : AutocorrectTransactionResult

    data class Rejected(val reason: AutocorrectRejection) : AutocorrectTransactionResult

    data class EditorFailure(
        val operation: AutocorrectEditorOperation,
        val batchCleanup: AutocorrectBatchCleanup? = null,
    ) : AutocorrectTransactionResult

    data class IndeterminateMutation(
        val operation: AutocorrectEditorOperation,
        val batchCleanup: AutocorrectBatchCleanup,
    ) : AutocorrectTransactionResult
}

enum class AutocorrectRejection {
    STALE_IDENTITY,
    CONTEXT_UNAVAILABLE,
    SELECTION_NOT_COLLAPSED,
    INVALID_TOKEN,
    SAME_CORRECTION,
    TOKEN_MISMATCH,
    EDITOR_PRECONDITION_CHANGED,
}

/** Which editor call failed, named in the field log only. */
enum class AutocorrectEditorOperation {
    BEGIN_BATCH,
    /** The extracted-text path, [AutocorrectEditor.attemptVerifiedReplacement]. */
    VERIFIED_REPLACEMENT,
    /**
     * The cursor-relative path, [AutocorrectEditor.attemptRelativeReplacement]. It once logged
     * VERIFIED_REPLACEMENT too, which sent #275 after the wrong path.
     */
    RELATIVE_REPLACEMENT,
}

/** Coordinates fail-closed autocorrect and its undo without issuing deletion calls. */
object AutocorrectEditorTransaction {

    /**
     * Replaces the token before the cursor with [correction] followed by [trailing].
     *
     * [textReplacement] writes the phrase of a personal dictionary shortcut (#424): the shortcut
     * may hold digits (`adr1`) and the phrase any text on one line (`12 rue de la Paix`), as iOS
     * #1022. Every other check is the same.
     */
    fun apply(
        editor: AutocorrectEditor,
        original: String,
        correction: String,
        identityEligible: Boolean,
        trailing: String = " ",
        textReplacement: Boolean = false,
    ): AutocorrectTransactionResult {
        val normalizedOriginal = original.nfc()
        val normalizedCorrection = correction.nfc()
        validateRequest(normalizedOriginal, normalizedCorrection, identityEligible, textReplacement)?.let { return it }
        val snapshot = readSnapshot(editor)
            ?: return applyRelative(editor, normalizedOriginal, normalizedCorrection, trailing, textReplacement)
        val match = matchTokenAtCursor(snapshot, normalizedOriginal, textReplacement)
            ?: return snapshotValidationFailure(snapshot, normalizedOriginal)

        val insertedCorrection = normalizedCorrection
        return replace(
            editor,
            AutocorrectReplacement(
                expectedSnapshot = snapshot,
                absoluteStart = match.absoluteStart,
                absoluteEnd = match.absoluteEnd,
                expectedText = match.editorText,
                replacement = insertedCorrection + trailing,
            ),
        ) { cleanup ->
            AutocorrectTransactionResult.Applied(
                AutocorrectUndo(match.editorText, insertedCorrection, trailing, textReplacement),
                cleanup,
            )
        }
    }

    /** Applies a correction through the cursor-relative path, for editors with no extracted text. */
    private fun applyRelative(
        editor: AutocorrectEditor,
        original: String,
        correction: String,
        trailing: String,
        textReplacement: Boolean,
    ): AutocorrectTransactionResult {
        val outcome = withBatch(editor, correction + trailing) {
            editor.attemptRelativeReplacement(original, correction + trailing)
        }
        return when (outcome.result) {
            AutocorrectReplacementOutcome.Applied -> AutocorrectTransactionResult.Applied(
                AutocorrectUndo(original, correction, trailing, textReplacement),
                outcome.cleanup,
            )
            AutocorrectReplacementOutcome.RejectedUnchanged ->
                rejected(AutocorrectRejection.EDITOR_PRECONDITION_CHANGED)
            AutocorrectReplacementOutcome.FailedUnchanged, null ->
                AutocorrectTransactionResult.EditorFailure(
                    AutocorrectEditorOperation.RELATIVE_REPLACEMENT,
                    outcome.cleanup,
                )
            AutocorrectReplacementOutcome.IndeterminateMutation ->
                AutocorrectTransactionResult.IndeterminateMutation(
                    AutocorrectEditorOperation.RELATIVE_REPLACEMENT,
                    outcome.cleanup,
                )
        }
    }

    private data class BatchOutcome(
        val result: AutocorrectReplacementOutcome?,
        val cleanup: AutocorrectBatchCleanup,
    )

    /**
     * Runs [body] inside a batch edit. An indeterminate result is read once more after the batch
     * ends: if the text before the cursor then ends with [expected], the replacement is proven.
     */
    private fun withBatch(
        editor: AutocorrectEditor,
        expected: String,
        body: () -> AutocorrectReplacementOutcome,
    ): BatchOutcome {
        val began = try {
            editor.beginBatchEdit()
        } catch (_: Exception) {
            false
        }
        val result = if (began) {
            try {
                body()
            } catch (_: Exception) {
                AutocorrectReplacementOutcome.IndeterminateMutation
            }
        } else {
            null
        }
        val cleanup = try {
            if (editor.endBatchEdit()) AutocorrectBatchCleanup.SUCCEEDED else AutocorrectBatchCleanup.FAILED
        } catch (_: Exception) {
            AutocorrectBatchCleanup.FAILED
        }
        val settled = if (result == AutocorrectReplacementOutcome.IndeterminateMutation && tailMatches(editor, expected)) {
            AutocorrectReplacementOutcome.Applied
        } else {
            result
        }
        return BatchOutcome(settled, cleanup)
    }

    private fun tailMatches(editor: AutocorrectEditor, expected: String): Boolean = try {
        editor.tailMatches(expected) == true
    } catch (_: Exception) {
        false
    }

    fun undo(
        editor: AutocorrectEditor,
        undo: AutocorrectUndo,
        identityEligible: Boolean,
    ): AutocorrectTransactionResult {
        val normalizedOriginal = undo.original.nfc()
        val normalizedCorrection = undo.correction.nfc()
        validateRequest(normalizedOriginal, normalizedCorrection, identityEligible, undo.textReplacement)
            ?.let { return it }
        val snapshot = readSnapshot(editor)
            ?: return undoRelative(editor, normalizedCorrection + undo.trailing, normalizedOriginal + undo.trailing)
        val match = matchCorrectionAndTrailingAtCursor(snapshot, normalizedCorrection, undo.trailing, undo.textReplacement)
            ?: return snapshotValidationFailure(snapshot, normalizedCorrection, undo.trailing)

        return replace(
            editor,
            AutocorrectReplacement(
                expectedSnapshot = snapshot,
                absoluteStart = match.absoluteStart,
                absoluteEnd = match.absoluteEnd,
                expectedText = match.editorText,
                replacement = undo.original + undo.trailing,
            ),
        ) { cleanup -> AutocorrectTransactionResult.Restored(cleanup) }
    }

    /**
     * Reverses a relative correction, restoring the original token before its trailing text.
     *
     * @param written the correction followed by its trailing text.
     * @param restored the original token followed by the same trailing text.
     */
    private fun undoRelative(
        editor: AutocorrectEditor,
        written: String,
        restored: String,
    ): AutocorrectTransactionResult {
        val outcome = withBatch(editor, restored) { editor.attemptRelativeReplacement(written, restored) }
        return when (outcome.result) {
            AutocorrectReplacementOutcome.Applied ->
                AutocorrectTransactionResult.Restored(outcome.cleanup)
            AutocorrectReplacementOutcome.RejectedUnchanged ->
                rejected(AutocorrectRejection.EDITOR_PRECONDITION_CHANGED)
            AutocorrectReplacementOutcome.FailedUnchanged, null ->
                AutocorrectTransactionResult.EditorFailure(
                    AutocorrectEditorOperation.RELATIVE_REPLACEMENT,
                    outcome.cleanup,
                )
            AutocorrectReplacementOutcome.IndeterminateMutation ->
                AutocorrectTransactionResult.IndeterminateMutation(
                    AutocorrectEditorOperation.RELATIVE_REPLACEMENT,
                    outcome.cleanup,
                )
        }
    }

    private fun validateRequest(
        original: String,
        correction: String,
        identityEligible: Boolean,
        textReplacement: Boolean = false,
    ): AutocorrectTransactionResult.Rejected? = when {
        !identityEligible -> rejected(AutocorrectRejection.STALE_IDENTITY)
        textReplacement -> when {
            !AutocorrectToken.isShortcutToken(original) || correction.isBlank() ||
                correction.any { it == '\n' || it == '\r' } -> rejected(AutocorrectRejection.INVALID_TOKEN)
            original == correction -> rejected(AutocorrectRejection.SAME_CORRECTION)
            else -> null
        }
        // Two words only for the English revision (#437): `well see` → `we'll see`.
        !AutocorrectToken.isLetterWords(original) || !AutocorrectToken.isLetterWords(correction) -> rejected(AutocorrectRejection.INVALID_TOKEN)
        original == correction -> rejected(AutocorrectRejection.SAME_CORRECTION)
        else -> null
    }

    private data class Match(val editorText: String, val absoluteStart: Int, val absoluteEnd: Int)

    private fun matchTokenAtCursor(
        snapshot: AutocorrectEditorSnapshot,
        expectedNfc: String,
        textReplacement: Boolean = false,
    ): Match? {
        if (!snapshot.hasValidCollapsedSelection()) return null
        val cursor = snapshot.selectionStart
        if (!snapshot.hasProvenRightTokenBoundary(cursor, textReplacement)) return null
        if (!textReplacement && ' ' in expectedNfc) {
            // Two words, the English revision (#437): found by their length, as the spatial
            // decoder's two words are found for an undo.
            val start = cursor - expectedNfc.length
            if (start < 0 || !snapshot.hasProvenLeftTokenBoundary(start)) return null
            val editorText = snapshot.text.substring(start, cursor)
            if (!AutocorrectToken.isLetterWords(editorText) || editorText.nfc() != expectedNfc) return null
            return snapshot.match(editorText, start, cursor)
        }
        var start = cursor
        while (start > 0) {
            val codePoint = snapshot.text.codePointBefore(start)
            if (!codePoint.isTokenCodePoint(textReplacement)) break
            start -= Character.charCount(codePoint)
        }
        if (!snapshot.hasProvenLeftTokenBoundary(start, textReplacement)) return null
        val editorToken = snapshot.text.substring(start, cursor)
        val shaped = if (textReplacement) {
            AutocorrectToken.isShortcutToken(editorToken)
        } else {
            AutocorrectToken.isLetterToken(editorToken)
        }
        if (!shaped || editorToken.nfc() != expectedNfc) return null
        return snapshot.match(editorToken, start, cursor)
    }

    private fun matchCorrectionAndTrailingAtCursor(
        snapshot: AutocorrectEditorSnapshot,
        expectedCorrectionNfc: String,
        trailing: String,
        textReplacement: Boolean = false,
    ): Match? {
        if (!snapshot.hasValidCollapsedSelection()) return null
        val cursor = snapshot.selectionStart
        if (!snapshot.text.startsWith(trailing, cursor - trailing.length) || !snapshot.hasProvenRightTokenBoundary(cursor)) {
            return null
        }
        val tokenEnd = cursor - trailing.length
        if (textReplacement) {
            // A phrase is any text on one line: it is found by its length, not by a token walk.
            val tokenStart = tokenEnd - expectedCorrectionNfc.length
            if (tokenStart < 0 || !snapshot.hasProvenLeftTokenBoundary(tokenStart, textReplacement = true)) return null
            if (snapshot.text.substring(tokenStart, tokenEnd) != expectedCorrectionNfc) return null
            return snapshot.match(snapshot.text.substring(tokenStart, cursor), tokenStart, cursor)
        }
        var tokenStart = tokenEnd
        if (' ' in expectedCorrectionNfc) {
            // Two words from the spatial decoder (#385): the token walk would stop at their space.
            tokenStart -= expectedCorrectionNfc.length
            if (tokenStart < 0) return null
        }
        while (tokenStart > 0) {
            val codePoint = snapshot.text.codePointBefore(tokenStart)
            if (!codePoint.isTokenCodePoint()) break
            tokenStart -= Character.charCount(codePoint)
        }
        if (!snapshot.hasProvenLeftTokenBoundary(tokenStart)) return null
        val token = snapshot.text.substring(tokenStart, tokenEnd)
        if (!AutocorrectToken.isLetterWords(token) || token.nfc() != expectedCorrectionNfc) return null
        return snapshot.match(snapshot.text.substring(tokenStart, cursor), tokenStart, cursor)
    }

    private fun snapshotValidationFailure(
        snapshot: AutocorrectEditorSnapshot,
        expectedNfc: String,
        trailing: String = "",
    ): AutocorrectTransactionResult.Rejected {
        if (!snapshot.hasValidCollapsedSelection()) {
            return if (snapshot.selectionStart != snapshot.selectionEnd) {
                rejected(AutocorrectRejection.SELECTION_NOT_COLLAPSED)
            } else {
                rejected(AutocorrectRejection.CONTEXT_UNAVAILABLE)
            }
        }
        val cursor = snapshot.selectionStart
        if (cursor < snapshot.text.length && snapshot.text.codePointAt(cursor).isTokenCodePoint()) {
            return rejected(AutocorrectRejection.TOKEN_MISMATCH)
        }
        val trailingAtCursor = trailing.isNotEmpty() && snapshot.text.startsWith(trailing, cursor - trailing.length)
        val tokenEnd = if (trailingAtCursor) cursor - trailing.length else cursor
        var start = tokenEnd
        while (start > 0 && snapshot.text.codePointBefore(start).isTokenCodePoint()) {
            start -= Character.charCount(snapshot.text.codePointBefore(start))
        }
        if (!snapshot.hasProvenLeftTokenBoundary(start) || !snapshot.hasProvenRightTokenBoundary(cursor)) {
            return rejected(AutocorrectRejection.CONTEXT_UNAVAILABLE)
        }
        val candidate = snapshot.text.substring(start, tokenEnd)
        return if (candidate.nfc() == expectedNfc && trailing.isEmpty()) {
            rejected(AutocorrectRejection.CONTEXT_UNAVAILABLE)
        } else {
            rejected(AutocorrectRejection.TOKEN_MISMATCH)
        }
    }

    private fun replace(
        editor: AutocorrectEditor,
        request: AutocorrectReplacement,
        appliedResult: (AutocorrectBatchCleanup) -> AutocorrectTransactionResult,
    ): AutocorrectTransactionResult {
        var beginSucceeded: Boolean
        var outcome: AutocorrectReplacementOutcome? = null
        beginSucceeded = try {
            editor.beginBatchEdit()
        } catch (_: Exception) {
            false
        }
        if (beginSucceeded) {
            outcome = try {
                editor.attemptVerifiedReplacement(request)
            } catch (_: Exception) {
                AutocorrectReplacementOutcome.IndeterminateMutation
            }
        }

        // InputConnection implementations are inconsistent about begin's Boolean/exception
        // semantics. Once begin was invoked, end is always attempted exactly once.
        val cleanup = try {
            if (editor.endBatchEdit()) AutocorrectBatchCleanup.SUCCEEDED else AutocorrectBatchCleanup.FAILED
        } catch (_: Exception) {
            AutocorrectBatchCleanup.FAILED
        }

        if (!beginSucceeded) {
            return AutocorrectTransactionResult.EditorFailure(
                AutocorrectEditorOperation.BEGIN_BATCH,
                cleanup,
            )
        }
        return when (outcome) {
            AutocorrectReplacementOutcome.Applied -> appliedResult(cleanup)
            AutocorrectReplacementOutcome.RejectedUnchanged ->
                rejected(AutocorrectRejection.EDITOR_PRECONDITION_CHANGED)
            AutocorrectReplacementOutcome.FailedUnchanged ->
                AutocorrectTransactionResult.EditorFailure(AutocorrectEditorOperation.VERIFIED_REPLACEMENT, cleanup)
            AutocorrectReplacementOutcome.IndeterminateMutation, null ->
                AutocorrectTransactionResult.IndeterminateMutation(
                    AutocorrectEditorOperation.VERIFIED_REPLACEMENT,
                    cleanup,
                )
        }
    }

    private fun AutocorrectEditorSnapshot.hasValidCollapsedSelection(): Boolean =
        selectionStart == selectionEnd &&
            selectionStart in 0..text.length &&
            startOffset >= 0 &&
            startOffset <= Int.MAX_VALUE - selectionStart

    private fun AutocorrectEditorSnapshot.hasProvenLeftTokenBoundary(
        start: Int,
        textReplacement: Boolean = false,
    ): Boolean = when {
        start > 0 -> !text.codePointBefore(start).isTokenCodePoint(textReplacement)
        else -> startOffset == 0 && textStartsAtDocumentStart
    }

    private fun AutocorrectEditorSnapshot.hasProvenRightTokenBoundary(
        cursor: Int,
        textReplacement: Boolean = false,
    ): Boolean = when {
        cursor < text.length -> !text.codePointAt(cursor).isTokenCodePoint(textReplacement)
        else -> textEndsAtDocumentEnd
    }

    private fun AutocorrectEditorSnapshot.match(editorText: String, start: Int, end: Int): Match? {
        val absoluteStart = startOffset.toLong() + start
        val absoluteEnd = startOffset.toLong() + end
        if (absoluteStart !in 0..Int.MAX_VALUE.toLong() || absoluteEnd !in 0..Int.MAX_VALUE.toLong()) return null
        return Match(editorText, absoluteStart.toInt(), absoluteEnd.toInt())
    }

    private fun readSnapshot(editor: AutocorrectEditor): AutocorrectEditorSnapshot? = try {
        editor.snapshot()
    } catch (_: Exception) {
        null
    }

    private fun String.nfc(): String = Normalizer.normalize(this, Normalizer.Form.NFC)

    /**
     * Whether a code point belongs to the token under the cursor, for boundary scanning.
     *
     * This must agree with how the service isolates the current word, which splits only on spaces
     * and newlines. Stopping the scan at an apostrophe made the editor see `ordinateur` where the
     * service had offered `l'ordinateur`, and the mismatch rejected the correction.
     */
    private fun Int.isTokenCodePoint(withDigits: Boolean = false): Boolean =
        Character.isLetter(this) || AutocorrectToken.isCombiningMark(this) || AutocorrectToken.isSeparator(this) ||
            withDigits && Character.isDigit(this)

    private fun rejected(reason: AutocorrectRejection) = AutocorrectTransactionResult.Rejected(reason)
}
