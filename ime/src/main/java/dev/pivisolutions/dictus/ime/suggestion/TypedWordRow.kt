package dev.pivisolutions.dictus.ime.suggestion

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * What the published completion row says of the typed word: Space keeps it and the other slots
 * are corrections offered for a tap ([keepsTypedWord], iOS `.candidates`, #388), or Space replaces
 * it ([correctsTypedWord], iOS `.corrections`, #458). The capsule bar quotes the typed word in
 * both cases.
 *
 * Both describe one published row only. A new lookup or an emptied row clears them: the bar shows
 * the typed word alone while its lookup is pending (#374), and must not quote it there on the
 * strength of the previous word's row.
 */
internal class TypedWordRow {
    private val _keepsTypedWord = MutableStateFlow(false)
    val keepsTypedWord: StateFlow<Boolean> = _keepsTypedWord.asStateFlow()

    private val _correctsTypedWord = MutableStateFlow(false)
    val correctsTypedWord: StateFlow<Boolean> = _correctsTypedWord.asStateFlow()

    fun published(keepsTypedWord: Boolean, correctsTypedWord: Boolean) {
        _keepsTypedWord.value = keepsTypedWord
        _correctsTypedWord.value = correctsTypedWord
    }

    fun clear() {
        _keepsTypedWord.value = false
        _correctsTypedWord.value = false
    }
}
