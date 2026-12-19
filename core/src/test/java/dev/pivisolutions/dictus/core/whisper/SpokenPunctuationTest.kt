package dev.pivisolutions.dictus.core.whisper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Port of `getdictus/dictus-desktop#127` (`spoken_punctuation.rs` test table) plus French spacing
 * tests on model-emitted `!`, `?`, `;`, and `:` (#569).
 */
class SpokenPunctuationTest {

    private data class Row(
        val language: String,
        val translateToEnglish: Boolean,
        val input: String,
        val expected: String,
        val why: String,
    )

    private val desktopRows = listOf(
        // French
        Row(
            "fr", false,
            "Bonjour virgule comment ça va point d'interrogation",
            "Bonjour, comment ça va ?",
            "comma and question mark; French space before ?",
        ),
        Row(
            "fr", false,
            "c'est fini point on continue",
            "c'est fini. On continue",
            "period capitalizes the next word",
        ),
        Row(
            "fr", false,
            "attention point d'exclamation",
            "attention !",
            "French space before !",
        ),
        Row(
            "fr", false,
            "d'abord point-virgule ensuite",
            "d'abord ; ensuite",
            "hyphenated semicolon; d'abord is not the article d'",
        ),
        Row(
            "fr", false,
            "d'abord point virgule ensuite",
            "d'abord ; ensuite",
            "two-word semicolon wins over point + virgule",
        ),
        Row(
            "fr", false,
            "première ligne retour à la ligne deuxième ligne",
            "première ligne\nDeuxième ligne",
            "line break capitalizes",
        ),
        Row(
            "fr", false,
            "fin à la ligne suite",
            "fin\nSuite",
            "short line-break cue",
        ),
        Row(
            "fr", false,
            "fin nouvelle ligne suite",
            "fin\nSuite",
            "nouvelle ligne",
        ),
        Row(
            "fr", false,
            "fin nouveau paragraphe suite",
            "fin\n\nSuite",
            "paragraph is two newlines",
        ),
        Row(
            "fr", false,
            "c'est fini point à la ligne la suite",
            "c'est fini.\nLa suite",
            "period then line break",
        ),
        Row(
            "fr", false,
            "C'est fini, point.",
            "C'est fini.",
            "spoken period replaces Whisper's comma and period",
        ),
        Row(
            "fr", false,
            "Bonjour. Virgule, ça va",
            "Bonjour, ça va",
            "spoken comma replaces Whisper's period and comma",
        ),
        Row(
            "fr", false,
            "Vraiment, point d'interrogation ?",
            "Vraiment ?",
            "Whisper's ? after the cue is absorbed",
        ),
        Row(
            "fr", false,
            "Fin. Retour à la ligne. Suite",
            "Fin.\nSuite",
            "a break keeps the sentence end before it, drops the period after",
        ),
        Row(
            "fr", false,
            "oui point évidemment",
            "oui. Évidemment",
            "capitalization is Unicode-aware",
        ),
        Row(
            "fr", false,
            "fin virgule point suite",
            "fin. Suite",
            "a mark right after another mark replaces it",
        ),
        Row(
            "fr", false,
            "Point à la ligne",
            ".\n",
            "a leading cue still emits its mark; trailing newline kept",
        ),
        Row(
            "fr", false,
            "fin à la ligne",
            "fin\n",
            "trailing newline kept",
        ),
        Row(
            "fr", false,
            "virgule suite",
            ", suite",
            "leading mark has no space before it",
        ),
        Row(
            "fr-FR", false,
            "fin point suite",
            "fin. Suite",
            "region subtag is ignored",
        ),
        Row(
            "fr", false,
            "Point d’interrogation",
            "?",
            "curly apostrophe matches",
        ),
        Row(
            "fr", false,
            "c'est un point de vue intéressant",
            "c'est un point de vue intéressant",
            "article before point",
        ),
        Row(
            "fr", false,
            "le point important est là",
            "le point important est là",
            "article before, adjective after",
        ),
        Row(
            "fr", false,
            "à ce point",
            "à ce point",
            "demonstrative before point",
        ),
        Row(
            "fr", false,
            "il faut mettre une virgule ici",
            "il faut mettre une virgule ici",
            "article before virgule",
        ),
        Row(
            "fr", false,
            "il y a deux points",
            "il y a deux points",
            "plural is never a cue",
        ),
        Row(
            "fr", false,
            "trois virgule cinq",
            "trois virgule cinq",
            "number word before virgule",
        ),
        Row(
            "fr", false,
            "version 2 point 0",
            "version 2 point 0",
            "digits around point",
        ),
        Row(
            "fr", false,
            "point de vue",
            "point de vue",
            "de after point",
        ),
        Row(
            "fr", false,
            "un point d'interrogation",
            "un point d'interrogation",
            "article before the longest cue",
        ),
        Row(
            "fr", false,
            "un point à la ligne",
            "un point à la ligne",
            "a blocked cue's words are not rescanned as à la ligne",
        ),
        Row(
            "fr", false,
            "le point d'eau",
            "le point d'eau",
            "elided article after point",
        ),
        Row(
            "fr", false,
            "je suis à la ligne de départ",
            "je suis à la ligne de départ",
            "de after à la ligne",
        ),
        Row(
            "fr", false,
            "cuit à point",
            "cuit à point",
            "à before point",
        ),
        Row(
            "fr", false,
            "faire le point",
            "faire le point",
            "article before point",
        ),
        Row(
            "fr", false,
            "le dernier point",
            "le dernier point",
            "prenominal adjective before point",
        ),
        Row(
            "fr", false,
            "la deuxième virgule",
            "la deuxième virgule",
            "ordinal in -ième before any cue",
        ),
        // English
        Row(
            "en", false,
            "hello comma how are you question mark",
            "hello, how are you?",
            "no space before ? in English",
        ),
        Row("en", false, "done period next", "done. Next", "period"),
        Row("en", false, "done full stop next", "done. Next", "full stop"),
        Row("en", false, "wow exclamation mark", "wow!", "exclamation mark"),
        Row("en", false, "wow exclamation point", "wow!", "exclamation point"),
        Row(
            "en", false,
            "first semicolon second",
            "first; second",
            "noun modifiers only block cues that are also everyday nouns",
        ),
        Row(
            "en", false,
            "line one new line line two",
            "line one\nLine two",
            "'one' is not a blocker",
        ),
        Row("en", false, "end new paragraph start", "end\n\nStart", "paragraph"),
        Row(
            "en", false,
            "It's done, period.",
            "It's done.",
            "spoken period replaces Whisper punctuation",
        ),
        Row("en-US", false, "yes newline no", "yes\nNo", "single-word newline"),
        Row("en", false, "a period of time", "a period of time", "article before, of after"),
        Row("en", false, "the period was long", "the period was long", "article before period"),
        Row("en", false, "the first period was long", "the first period was long", "adjective before period"),
        Row("en", false, "add a comma here", "add a comma here", "article before comma"),
        Row("en", false, "the new line of products", "the new line of products", "article before new line"),
        Row("en", false, "a full stop", "a full stop", "article before full stop"),
        Row("en", false, "version 3 period", "version 3 period", "digit before period"),
        // Auto
        Row(
            "auto", false,
            "je pense que c'est fini point on continue",
            "je pense que c'est fini. On continue",
            "French markers win",
        ),
        Row(
            "auto", false,
            "that is a good point and we agree",
            "that is a good point and we agree",
            "English: point is no English cue",
        ),
        Row(
            "auto", false,
            "I think it is done period next",
            "I think it is done. Next",
            "English markers win",
        ),
        Row(
            "auto", false,
            "bonjour point",
            "bonjour point",
            "no evidence: bare point is excluded",
        ),
        Row(
            "auto", false,
            "bonjour virgule",
            "bonjour,",
            "virgule is French evidence",
        ),
        Row(
            "auto", false,
            "hello question mark",
            "hello?",
            "no evidence: other cues apply in their own language",
        ),
        // Demo sentences
        Row(
            "fr", false,
            "Bonjour virgule je teste la dictée point à la ligne c'est un point de vue intéressant point est-ce que ça marche point d'interrogation",
            "Bonjour, je teste la dictée.\nC'est un point de vue intéressant. Est-ce que ça marche ?",
            "FR demo",
        ),
        Row(
            "fr", false,
            "Bonjour virgule, je teste la dictée, point à la ligne. C'est un point de vue intéressant, point. Est-ce que ça marche, point d'interrogation ?",
            "Bonjour, je teste la dictée.\nC'est un point de vue intéressant. Est-ce que ça marche ?",
            "FR demo with Whisper punctuation",
        ),
        Row(
            "en", false,
            "Hello comma this is a test period new line we need a period of time to decide question mark",
            "Hello, this is a test.\nWe need a period of time to decide?",
            "EN demo",
        ),
        Row(
            "en", false,
            "Hello, comma, this is a test. Period. New line. We need a period of time to decide, question mark?",
            "Hello, this is a test.\nWe need a period of time to decide?",
            "EN demo with Whisper punctuation",
        ),
        // Review fixes
        Row(
            "fr", false,
            "fin point à la ligne virgule suite",
            "fin,\nSuite",
            "a mark replacing point à la ligne keeps its line break",
        ),
        Row(
            "fr", false,
            "fin point à la ligne virgule point suite",
            "fin.\nSuite",
            "the line break survives a second replacement",
        ),
        Row(
            "en", false,
            "(hello period)",
            "(hello.)",
            "no space before a closing parenthesis",
        ),
        Row(
            "en", false,
            "she said \"done period\" and left",
            "she said \"done.\" And left",
            "no space before a closing quote",
        ),
        Row(
            "en", false,
            "it was “over period” then",
            "it was “over.” Then",
            "no space before a curly closing quote",
        ),
        Row(
            "fr", false,
            "il a dit « c'est fini point » puis",
            "il a dit « c'est fini. » Puis",
            "French guillemets keep their inner space",
        ),
        // Unaccented "A la ligne" at the start of a sentence
        Row(
            "fr", false,
            "Bonjour, je teste la dictée. A la ligne c'est un point de vue intéressant. Est-ce que ça marche ?",
            "Bonjour, je teste la dictée.\nC'est un point de vue intéressant. Est-ce que ça marche ?",
            "Whisper Turbo output of the FR demo: its own period stays, no double period",
        ),
        Row(
            "fr", false,
            "la dictée. A la ligne, c'est fini",
            "la dictée.\nC'est fini",
            "comma after the cue is absorbed",
        ),
        Row(
            "fr", false,
            "fin. a la ligne suite",
            "fin.\nSuite",
            "lowercase unaccented cue after a period",
        ),
        Row(
            "fr", false,
            "fin ? A la ligne suite",
            "fin ?\nSuite",
            "after a question mark",
        ),
        Row(
            "fr", false,
            "fin\nA la ligne suite",
            "fin\n\nSuite",
            "after a line break",
        ),
        Row(
            "fr", false,
            "A la ligne suite",
            "\nSuite",
            "at the start of the text",
        ),
        Row(
            "fr", false,
            "fin. Point a la ligne suite",
            "fin.\nSuite",
            "unaccented point à la ligne at a sentence start replaces Whisper's period",
        ),
        Row(
            "fr", false,
            "fin point a la ligne suite",
            "fin.\nSuite",
            "a period emitted by a cue starts a sentence too",
        ),
        Row(
            "fr", false,
            "il a la ligne fixe",
            "il a la ligne fixe",
            "mid-sentence a la ligne is the verb avoir",
        ),
        Row(
            "fr", false,
            "Il a la ligne. A la ligne de départ",
            "Il a la ligne. A la ligne de départ",
            "verb mid-sentence; de after the cue at a sentence start",
        ),
        Row(
            "fr", false,
            "le point a la ligne suivante",
            "le point a la ligne suivante",
            "unaccented point a la ligne mid-sentence is not a cue",
        ),
        Row(
            "auto", false,
            "Bonjour, je teste la dictée. A la ligne, c'est un point de vue intéressant. Est-ce que ça marche ?",
            "Bonjour, je teste la dictée.\nC'est un point de vue intéressant. Est-ce que ça marche ?",
            "Whisper Turbo auto output of the FR demo",
        ),
        // Other
        Row("de", false, "hallo virgule comma", "hallo virgule comma", "unsupported language"),
        Row("zh-Hans", false, "comma", "comma", "unsupported language"),
        Row("fr", true, "done period next", "done. Next", "translation outputs English"),
        Row("fr", true, "fini virgule", "fini virgule", "translation ignores French cues"),
    )

    private val frenchSpacingRows = listOf(
        // Model-emitted ! ? ; : in French
        Row("fr", false, "Bonjour!", "Bonjour !", "model-emitted exclamation mark"),
        Row("fr", false, "Ça marche?", "Ça marche ?", "model-emitted question mark"),
        Row("fr", false, "Oui; non", "Oui ; non", "model-emitted semicolon"),
        Row("fr", false, "Attention: ici", "Attention : ici", "model-emitted colon"),
        Row("fr", false, "Attention:", "Attention :", "trailing colon at end of text"),
        Row("fr", false, "Liste:\nUn", "Liste :\nUn", "colon before newline"),
        Row("fr-FR", false, "Bonjour!", "Bonjour !", "region subtag still applies French spacing"),
        // Already spaced and multiple spaces
        Row("fr", false, "Bonjour !", "Bonjour !", "already spaced stays single space"),
        Row("fr", false, "Bonjour  !", "Bonjour !", "double space collapsed to single space"),
        Row("fr", false, "Bonjour   ?", "Bonjour ?", "multiple spaces collapsed"),
        Row("fr", false, "Oui\t; non", "Oui ; non", "tab before semicolon normalized to space"),
        Row("fr", false, "Bonjour\u00A0!", "Bonjour\u00A0!", "single NBSP preserved"),
        Row("fr", false, "Bonjour\u202F?", "Bonjour\u202F?", "single narrow NBSP preserved"),
        // Repeated punctuation and ellipsis
        Row("fr", false, "Quoi?!", "Quoi ?!", "space before cluster, none between ? and !"),
        Row("fr", false, "Quoi!?", "Quoi !?", "space before cluster, none between ! and ?"),
        Row("fr", false, "Super!!", "Super !!", "space before repeated !, none between them"),
        Row("fr", false, "Hein???", "Hein ???", "space before repeated ?"),
        Row("fr", false, "Quoi  ?!", "Quoi ?!", "multiple spaces before cluster normalized"),
        Row("fr", false, "Bonjour...", "Bonjour...", "ellipsis untouched"),
        Row("fr", false, "Vraiment...?", "Vraiment... ?", "question mark after ellipsis spaced"),
        // URLs, times, ratios, technical tokens untouched
        Row("fr", false, "https://dictus.app", "https://dictus.app", "HTTPS URL untouched"),
        Row("fr", false, "http://example.com:8080/page?a=1&b=2", "http://example.com:8080/page?a=1&b=2", "URL port and query string untouched"),
        Row("fr", false, "mailto:contact@dictus.app?subject=test", "mailto:contact@dictus.app?subject=test", "mailto URI untouched"),
        Row("fr", false, "www.dictus.app/search?q=1", "www.dictus.app/search?q=1", "www URL query untouched"),
        Row("fr", false, "Va sur https://dictus.app!", "Va sur https://dictus.app !", "sentence ! after URL still spaced"),
        Row("fr", false, "14:30", "14:30", "time untouched"),
        Row("fr", false, "9:05", "9:05", "single-digit hour time untouched"),
        Row("fr", false, "08:00:00", "08:00:00", "hh:mm:ss time untouched"),
        Row("fr", false, "3:2", "3:2", "ratio/score untouched"),
        Row("fr", false, "Rendez-vous à 14:30!", "Rendez-vous à 14:30 !", "time untouched, trailing ! spaced"),
        Row("fr", false, "À 14:30: réunion", "À 14:30 : réunion", "time untouched, prose colon spaced"),
        Row("fr", false, "Score 3:2: incroyable!", "Score 3:2 : incroyable !", "ratio untouched, prose colon and ! spaced"),
        Row("fr", false, "std::vector", "std::vector", "double colon untouched"),
        // Line start, opening/closing delimiters
        Row("fr", false, "?", "?", "mark at start of text gets no leading space"),
        Row("fr", false, "Ligne 1\n?", "Ligne 1\n?", "mark at start of line gets no leading space"),
        Row("fr", false, "Ligne 1!\nLigne 2?", "Ligne 1 !\nLigne 2 ?", "multiline French spacing"),
        Row("fr", false, "(?)", "(?)", "mark right after opening paren untouched"),
        Row("fr", false, "C'est (super)!", "C'est (super) !", "mark after closing paren spaced"),
        Row("fr", false, "Il a dit « oui! »", "Il a dit « oui ! »", "mark inside guillemets spaced"),
        // Combined spoken cues + model-emitted punctuation
        Row(
            "fr", false,
            "Bonjour! Comment ça va point d'interrogation",
            "Bonjour ! Comment ça va ?",
            "both model-emitted ! and spoken ? get French spacing",
        ),
        Row(
            "fr", false,
            "fin! Retour à la ligne. Suite",
            "fin !\nSuite",
            "model-emitted ! before a spoken line break gets French spacing",
        ),
        // Excluded cues stay untouched (deux points, parentheses)
        Row("fr", false, "il y a deux points ici", "il y a deux points ici", "deux points stays excluded"),
        Row("fr", false, "ouvrir la parenthèse", "ouvrir la parenthèse", "parentheses stay excluded"),
        // Non-French and auto-detect
        Row("en", false, "Hello! How are you? Yes; note: fine", "Hello! How are you? Yes; note: fine", "English text unchanged"),
        Row("de", false, "Hallo! Wie geht's?", "Hallo! Wie geht's?", "German text unchanged"),
        Row("es", false, "Hola! Como estas?", "Hola! Como estas?", "Spanish text unchanged"),
        Row("fr", true, "Hello! How are you?", "Hello! How are you?", "translated output stays English"),
        Row("auto", false, "Est-ce que ça marche?", "Est-ce que ça marche ?", "auto-detected French gets spacing"),
        Row("auto", false, "C'est super! Voici la liste: un; deux.", "C'est super ! Voici la liste : un ; deux.", "auto-detected French spaces ! : ;"),
        Row("auto", false, "Bonjour virgule ça marche?", "Bonjour, ça marche ?", "virgule provides French evidence for spacing too"),
        Row("auto", false, "What is this? It is great!", "What is this? It is great!", "auto-detected English stays unspaced"),
        Row("auto", false, "Bonjour!", "Bonjour!", "auto with no language markers stays unchanged"),
        Row("auto", false, "Super!", "Super!", "auto single word with no markers stays unchanged"),
        // Review follow-up edge cases
        Row("fr", false, "Il est à la ligne suivante", "Il est à la ligne suivante", "suivante after à la ligne is a noun modifier"),
        Row("fr", false, "trente-deux virgule cinq", "trente-deux virgule cinq", "hyphenated French compound number before virgule"),
        Row("fr", false, "vingt-et-un virgule cinq", "vingt-et-un virgule cinq", "hyphenated compound number with et before virgule"),
        Row("fr", false, "Bonjour virgule Paul", "Bonjour, Paul", "ordinary cue still converts"),
        Row("en", false, "https://example.com/period", "https://example.com/period", "spoken cue inside URL path stays untouched"),
        Row("fr", false, "https://example.com/point", "https://example.com/point", "French spoken cue inside URL path stays untouched"),
        Row("en", false, "https://example.com period", "https://example.com.", "standalone cue after URL still converts"),
        Row("en", false, "Hello\n\nquestion mark", "Hello\n\n?", "existing line breaks before punctuation cue are preserved"),
        Row("fr", false, "fin virgule point à la ligne virgule suite", "fin,\nSuite", "current cue line break survives replacing a previous mark"),
        Row("fr", false, "https://[2001:db8::]/", "https://[2001:db8::]/", "IPv6 URL colons stay untouched"),
    )

    @Test
    fun `converts dictated cues and leaves ordinary words (Desktop table)`() {
        assertRows(desktopRows)
    }

    @Test
    fun `applies French spacing on model-emitted double punctuation`() {
        assertRows(frenchSpacingRows)
    }

    @Test
    fun `no output line ends with a space`() {
        for (row in desktopRows + frenchSpacingRows) {
            val actual = SpokenPunctuation.apply(row.input, row.language, row.translateToEnglish)
            assertTrue(
                "${row.input} -> $actual",
                actual.lines().all { !it.endsWith(' ') },
            )
        }
    }

    @Test
    fun `text without cue or French high mark is returned byte-identical`() {
        val input = "  hello ,  world  \n\tbonjour   "
        for (language in listOf("fr", "en", "auto")) {
            assertEquals(input, SpokenPunctuation.apply(input, language))
        }
    }

    private fun assertRows(rows: List<Row>) {
        val failures = rows.mapNotNull { row ->
            val actual = SpokenPunctuation.apply(row.input, row.language, row.translateToEnglish)
            if (actual != row.expected) {
                "[${row.language}] ${row.input.quote()}: expected ${row.expected.quote()}, got ${actual.quote()} (${row.why})"
            } else {
                null
            }
        }
        assertTrue("\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    private fun String.quote(): String = "\"${replace("\n", "\\n")}\""
}
