package dev.pivisolutions.dictus.trie

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Every word of a shipped `*_spellcheck.dict` with its stored score, read by walking the DTRI v1
 * nodes (`dictus_trie_format.h`).
 *
 * WHY not [NativeTrie]: the native side answers questions about one word. Listing the words needs
 * no native code, so it also runs in a plain JVM test on the real asset.
 *
 * The score is `65535 * ln(count + 1) / ln(max + 1)` (`tools/build_spellcheck_assets.py`): it keeps
 * the order of the counts, close counts sharing a score.
 */
object SpellWordList {
    private const val HEADER_SIZE = 32
    private const val VERSION = 1
    private const val WORD_COUNT_OFFSET = 12
    private const val ROOT_COUNT_OFFSET = 20
    private const val FLAG_MULTI_CHAR = 0x20
    private const val FLAG_TERMINAL = 0x10
    private val POINTER_SIZES = intArrayOf(0, 2, 3, 4)

    /** Throws on anything but a DTRI v1 dictionary. */
    fun read(data: ByteArray): Map<String, Int> {
        require(data.size > HEADER_SIZE && String(data, 0, 4, Charsets.US_ASCII) == "DTRI") { "Not a DTRI dictionary" }
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        require(buffer.getShort(4).toInt() == VERSION) { "Unsupported DTRI version" }
        val words = HashMap<String, Int>()

        fun readSiblings(start: Int, count: Int, prefix: String) {
            var offset = start
            repeat(count) {
                val flags = data[offset++].toInt() and 0xFF
                val length = if (flags and FLAG_MULTI_CHAR != 0) data[offset++].toInt() and 0xFF else 1
                val word = buildString(prefix.length + length) {
                    append(prefix)
                    repeat(length) {
                        append(buffer.getChar(offset))
                        offset += 2
                    }
                }
                if (flags and FLAG_TERMINAL != 0) {
                    words[word] = buffer.getShort(offset).toInt() and 0xFFFF
                    offset += 2
                }
                val pointerSize = POINTER_SIZES[flags ushr 6]
                if (pointerSize > 0) {
                    val children = data[offset++].toInt() and 0xFF
                    var child = 0
                    for (i in 0 until pointerSize) child = child or ((data[offset + i].toInt() and 0xFF) shl (8 * i))
                    offset += pointerSize
                    readSiblings(child, children, word)
                }
            }
        }
        readSiblings(HEADER_SIZE, data[ROOT_COUNT_OFFSET].toInt() and 0xFF, "")
        check(words.size == buffer.getInt(WORD_COUNT_OFFSET)) { "Truncated DTRI dictionary" }
        return words
    }
}
