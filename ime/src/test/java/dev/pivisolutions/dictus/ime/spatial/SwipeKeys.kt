package dev.pivisolutions.dictus.ime.spatial

import dev.pivisolutions.dictus.ime.spatial.bench.LetterPage

/**
 * iOS's letter pages for the swipe tests (getdictus/dictus-ios develop 48acfa2c,
 * DictusCore/Tests/DictusCoreTests/SwipeDecoderTests.swift:281-330, `SwipeKeys`): the keys of
 * [LetterPage], the iPhone 17 page iOS's decoder tests and swipe bench read, so a case ported from
 * them is drawn on the same page.
 */
internal object SwipeKeys {
    fun letterPage(language: String): KeyGrid = LetterPage(language).keys
}
