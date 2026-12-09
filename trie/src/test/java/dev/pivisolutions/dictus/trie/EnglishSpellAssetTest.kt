package dev.pivisolutions.dictus.trie

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * The shipped English trie without the reject list's words (#473), and otherwise unchanged:
 * `tools/build_spellcheck_assets.py` drops `tools/spellcheck-reject/en.txt` from the iOS list
 * that built the previous asset, so every other word keeps its stored frequency.
 */
class EnglishSpellAssetTest {
    private val words = readDtri(File("src/main/assets/en_spellcheck.dict").readBytes())

    @Test
    fun `the rejected tokens are gone`() {
        for (token in listOf("yn", "xine", "ti", "een", "bern", "s")) {
            assertFalse("$token is still in the English trie", token in words)
        }
    }

    @Test
    fun `the words the tokens stood for keep their frequency`() {
        // Scores of the previous asset (sha256 2721a68a…), read from it before the filter.
        val previous = mapOf(
            "to" to 63763, "been" to 55388, "is" to 61161,
            "wine" to 49112, "un" to 48606, "yin" to 39440,
        )
        assertEquals(previous, previous.keys.associateWith { words[it] })
    }

    @Test
    fun `every other word is the previous asset's`() {
        assertEquals(39_994, words.size)
        // sha256 of "word\tscore\n" over the previous asset's 40,000 words minus the six,
        // sorted by UTF-16 code unit: the same lines, the same scores.
        val lines = words.keys.sorted().joinToString("") { "$it\t${words.getValue(it)}\n" }
        val digest = MessageDigest.getInstance("SHA-256").digest(lines.toByteArray())
            .joinToString("") { "%02x".format(it) }
        assertEquals("da648ea3ffc4fa679d05164ab585b00a7e6ff098941c145f0628c075ac7a2c2f", digest)
    }

    /** Word to stored 16-bit score, walking the DTRI v1 nodes (`dictus_trie_format.h`). */
    private fun readDtri(data: ByteArray): Map<String, Int> {
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
        val result = HashMap<String, Int>()
        fun readList(start: Int, count: Int, prefix: String) {
            var offset = start
            repeat(count) {
                val flags = data[offset++].toInt() and 0xFF
                val length = if (flags and 0x20 != 0) data[offset++].toInt() and 0xFF else 1
                val word = buildString {
                    append(prefix)
                    repeat(length) { append(buffer.getChar(offset)); offset += 2 }
                }
                if (flags and 0x10 != 0) {
                    result[word] = buffer.getShort(offset).toInt() and 0xFFFF
                    offset += 2
                }
                val pointerSize = intArrayOf(0, 2, 3, 4)[flags ushr 6]
                if (pointerSize > 0) {
                    val children = data[offset++].toInt() and 0xFF
                    var child = 0
                    for (i in 0 until pointerSize) child = child or ((data[offset + i].toInt() and 0xFF) shl (8 * i))
                    offset += pointerSize
                    readList(child, children, word)
                }
            }
        }
        readList(32, data[20].toInt() and 0xFF, "")
        return result
    }
}
