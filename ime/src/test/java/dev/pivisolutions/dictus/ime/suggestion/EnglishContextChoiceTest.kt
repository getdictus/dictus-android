package dev.pivisolutions.dictus.ime.suggestion

import dev.pivisolutions.dictus.ime.spatial.TypingModel
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * English contractions chosen from the word pairs (#437), on the English model the keyboard ships
 * (`spatial/en.hextm`). The cases are iOS `EnglishContextChoiceTests` (dictus-ios #1114).
 */
class EnglishContextChoiceTest {
    private val pairs = TypingModel.file(File("src/main/assets/spatial/en.hextm"), "en")

    /** What Space writes for the last word of [context], the engine having kept it. */
    private fun spaced(context: String, capitals: Boolean = true, mayChange: (String) -> Boolean = { true }): String {
        val word = context.substringAfterLast(' ')
        return EnglishContextChoice.chosen(word, context, pairs, capitals, mayChange) ?: word
    }

    /** The text after Space commits the last word of [context], the word before committed by the Space before. */
    private fun revised(
        context: String,
        anchor: String? = null,
        capitals: Boolean = true,
        mayChange: (String) -> Boolean = { true },
    ): String {
        val word = context.substringAfterLast(' ')
        val revision = EnglishContextChoice.revision(
            context, word, anchor ?: context.dropLast(word.length), pairs, capitals, mayChange,
        ) ?: return context
        assertTrue(context.endsWith(revision.span))
        return context.dropLast(revision.span.length) + revision.replacement
    }

    @Test
    fun `id becomes I'd where it means I would, and stays an identifier`() {
        assertEquals("I'd", spaced("id"))
        assertEquals("and I'd rather", revised("and id rather"))
        assertEquals("id", spaced("my id"))
        assertEquals("my id number", revised("my id number"))
        assertEquals("the id card", revised("the id card"))
    }

    @Test
    fun `ill becomes I'll after a word that calls for it, and stays meaning sick`() {
        assertEquals("I'll", spaced("I think ill"))
        assertEquals("tomorrow I'll call", revised("tomorrow ill call"))
        assertEquals("ill", spaced("she is very ill"))
        assertEquals("ill", spaced("he was seriously ill"))
    }

    @Test
    fun `lets becomes let's at a sentence start, and the verb stays`() {
        assertEquals("let's", spaced("lets"))
        assertEquals("Let's", spaced("Lets"))
        assertEquals("ok let's do", revised("ok lets do"))
        assertEquals("lets", spaced("she lets"))
        assertEquals("she lets me", revised("she lets me"))
        assertEquals("it lets you", revised("it lets you"))
    }

    @Test
    fun `well becomes we'll once the next word is typed, and the adverb stays`() {
        assertEquals("Well", spaced("Well"))
        assertEquals("We'll see", revised("Well see"))
        assertEquals("hope we'll be", revised("hope well be"))
        assertEquals("well", spaced("pretty well"))
        assertEquals("well", spaced("as well"))
        assertEquals("Well that", revised("Well that"))
        assertEquals("doing well today", revised("doing well today"))
    }

    @Test
    fun `its becomes it's from the word before or after, and the possessive stays`() {
        assertEquals("it's", spaced("I think its"))
        assertEquals("It's raining", revised("Its raining"))
        assertEquals("you know it's late", revised("you know its late"))
        assertEquals("its", spaced("the dog hurt its"))
        assertEquals("with its own", revised("with its own"))
        assertEquals("the dog wagged its tail", revised("the dog wagged its tail"))
        assertEquals("on its way", revised("on its way"))
    }

    @Test
    fun `hell shell and wed`() {
        assertEquals("he'll", spaced("hell"))
        assertEquals("hell", spaced("the hell"))
        assertEquals("she'll be", revised("shell be"))
        assertEquals("a sea shell", revised("a sea shell"))
        assertEquals("we'd", spaced("wed"))
    }

    @Test
    fun `wont is written won't, a word in capitals stays`() {
        assertEquals("won't", spaced("I wont"))
        assertEquals("Won't", spaced("Wont"))
        assertEquals("WONT", spaced("I said WONT"))
        assertEquals("won't", EnglishContextChoice.sureFix("wont"))
        assertNull(EnglishContextChoice.sureFix("want"))
    }

    @Test
    fun `a learned word is never changed`() {
        assertEquals("its", spaced("I think its") { it != "its" })
        assertEquals("wont", spaced("I wont") { it != "wont" })
        assertEquals("Well see", revised("Well see") { it != "well" })
    }

    @Test
    fun `a word typed with its apostrophe or in capitals stays`() {
        assertEquals("it's", spaced("on it's"))
        assertEquals("it's own", revised("it's own"))
        assertEquals("it’s own", revised("it’s own"))
        assertEquals("ITS", spaced("I think ITS"))
        assertEquals("WELL see", revised("WELL see"))
    }

    @Test
    fun `no revision across punctuation`() {
        assertEquals("well, see", revised("well, see"))
        assertEquals("well. See", revised("well. See"))
    }

    @Test
    fun `a field without capitals gets no added capital`() {
        assertEquals("i'd", spaced("id", capitals = false))
        assertEquals("i'll", spaced("I think ill", capitals = false))
        assertEquals("and i'd rather", revised("and id rather", capitals = false))
        assertEquals("I'd", spaced("Id", capitals = false))
        assertEquals("it's", spaced("I think its", capitals = false))
    }

    @Test
    fun `the case of the typed word carries over`() {
        assertEquals("It's", EnglishContextChoice.matchContextCase("Its", "it's"))
        assertEquals("it's", EnglishContextChoice.matchContextCase("its", "it's"))
        assertEquals("I'd", EnglishContextChoice.matchContextCase("id", "I'd"))
        assertEquals("I'd", EnglishContextChoice.written("I'd", "id", hostAddsCapitals = true))
        assertNull(EnglishContextChoice.written("id", "id", hostAddsCapitals = false))
    }

    @Test
    fun `no revision when the text before the word is not what the last space left`() {
        assertEquals("Well see", revised("Well see", anchor = "Elsewhere entirely "))
        assertEquals("Well see", revised("Well see", anchor = "Well  "))
        assertNull(EnglishContextChoice.revision("Well see", "see", null, pairs, true) { true })
        assertNull(EnglishContextChoice.revision("Well see", "you", "Well ", pairs, true) { true })
    }

    @Test
    fun `a long anchor is matched on its end, a short one outright`() {
        val tail = "this is a long enough sentence. Well "
        assertEquals("abc " + tail.replace("Well", "We'll") + "see", revised("abc " + tail + "see", anchor = "zzz " + tail))
        assertEquals(tail + "see", revised(tail + "see", anchor = tail.replace(". Well", "! Well")))
        assertEquals("We'll see", revised("Well see", anchor = "Well "))
        assertEquals("Oh. Well see", revised("Oh. Well see", anchor = "Well "))
        assertEquals("Well see", revised("Well see", anchor = "Oh. Well "))
        assertEquals("Well see", revised("Well see", anchor = "ll "))
    }

    @Test
    fun `the revision keeps the spaces between the two words`() {
        assertEquals(
            EnglishContextChoice.Revision("Well  see", "We'll  see"),
            EnglishContextChoice.revision("Well  see", "see", "Well  ", pairs, true) { true },
        )
    }

    @Test
    fun `the previous word is read as Hex reads it`() {
        assertEquals("think", EnglishContextChoice.previousWord("I think its", "its"))
        assertNull(EnglishContextChoice.previousWord("Yes, its", "its"))
        assertNull(EnglishContextChoice.previousWord("its", "its"))
        assertEquals("you're", EnglishContextChoice.previousWord("you’re  well", "well"))
    }

    @Test
    fun `the groups are Hex's apostrophe groups only`() {
        assertTrue(EnglishContextChoice.isGroupWord("Its"))
        assertTrue(EnglishContextChoice.isGroupWord("we'll"))
        for (word in listOf("were", "your", "there", "then", "than", "wont")) {
            assertFalse(word, EnglishContextChoice.isGroupWord(word))
        }
    }

    @Test
    fun `the model's pair costs are Hex's`() {
        assertTrue(pairs.hasPair("i", "think"))
        assertFalse(pairs.hasPair("i", "zzzz"))
        assertNull(pairs.cost("zzzz", null))
        // A pair in the model costs less than the word's unigram backoff.
        assertTrue(pairs.cost("think", "i")!! < pairs.cost("think", null)!!)
    }
}
