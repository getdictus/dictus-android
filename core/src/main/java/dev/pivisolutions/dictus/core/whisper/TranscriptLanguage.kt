package dev.pivisolutions.dictus.core.whisper

/**
 * The language a transcript is written in, for an engine that chose it from the audio (Parakeet, or
 * Whisper on Automatic) and does not say which.
 *
 * iOS asks Apple's language recognizer (`PolishLanguageMix`). Android has none on every phone, so
 * this counts common words, as [SpokenPunctuation] does. The other languages are counted because a
 * word there can be a French or English one: "um" in German and Portuguese (#582), "cent" in Dutch,
 * which would become "100" (#574).
 */
object TranscriptLanguage {

    private val GERMAN_MARKERS = setOf(
        "der", "die", "das", "den", "dem", "und", "ist", "nicht", "ich", "wir", "ihr", "sie",
        "ein", "eine", "einen", "einem", "mit", "von", "für", "auf", "zu", "zum", "zur", "im",
        "bei", "uns", "mich", "wie", "auch", "aber", "noch", "habe", "haben", "sind", "wird", "uhr",
    )

    private val PORTUGUESE_MARKERS = setOf(
        "o", "os", "ao", "não", "uma", "é", "para", "por", "em", "eu", "ele", "ela", "você", "está",
        "mas", "isso", "são", "seu", "sua", "meu", "minha", "muito", "vou", "tem", "tenho", "quero",
    )

    // WHY the three lists below hold no word of another counted language: a tie means no language,
    // and « Este é um livro » would lose its "um" on an English keyboard. Left out: Portuguese
    // "este", "esta", "porque", "hemos", "más", "sono"; French "las", "alla", "perché", "anche";
    // English "van", "hay", "yo"; German "los", "heb", "Kost"; Italian "tengo"; "ho", in several.
    private val SPANISH_MARKERS = setOf(
        "el", "pero", "muy", "también", "cuando", "quiero", "estoy", "mañana", "gracias",
        "veinte", "treinta", "cuarenta", "cincuenta", "sesenta",
    )

    private val ITALIAN_MARKERS = setOf(
        "che", "di", "gli", "della", "nel", "è", "questo", "abbiamo", "siamo", "vorrei", "domani", "grazie",
    )

    private val DUTCH_MARKERS = setOf(
        "het", "een", "ik", "niet", "dat", "voor", "zijn", "wij", "ook", "maar", "naar", "deze",
        "heeft", "hebben", "uur",
    )

    /**
     * « Vijftig cent. » has no other Dutch word, and « cent » is a French hundred (#574). Left out:
     * "vier", "acht" and "elf", German too, and "tien", a French word.
     */
    private val DUTCH_NUMBERS = setOf(
        "twee", "drie", "vijf", "zes", "zeven", "negen", "twaalf", "dertien", "veertien", "vijftien", "zestien",
        "zeventien", "achttien", "negentien",
    )

    /** Alone or inside a compound, which Dutch writes as one word: « vijfentwintig », « tweehonderdvijf ». */
    private val DUTCH_NUMBER_PARTS = listOf(
        "twintig", "dertig", "veertig", "vijftig", "zestig", "zeventig", "tachtig", "negentig", "honderd", "duizend",
    )

    /**
     * Number words count too: without them « Vingt-trois euros. » or "Fifty cents." has no language,
     * and the keyboard's could read "cents" as a French hundred. Left out: the ones another
     * language has ("six", "cent", "million", Portuguese « onze », Dutch "ten", English "seize",
     * French « four ») and the articles.
     */
    private val FRENCH_NUMBERS = setOf(
        "deux", "trois", "quatre", "cinq", "sept", "huit", "neuf", "dix", "douze", "treize",
        "vingt", "vingts", "trente", "quarante", "cinquante", "soixante", "septante", "huitante", "octante", "nonante",
    )

    private val ENGLISH_NUMBERS = setOf(
        "two", "three", "five", "seven", "eight", "nine", "eleven", "twelve", "thirteen", "fourteen", "fifteen",
        "sixteen", "seventeen", "eighteen", "nineteen", "twenty", "thirty", "forty", "fifty", "sixty", "seventy",
        "eighty", "ninety", "hundred", "thousand",
    )

    /** The code of the language with the most common words in [text]; null when none leads. */
    fun of(text: String): String? {
        val words = SpokenPunctuation.words(text)
        val counts = mapOf(
            "fr" to words.count { it in SpokenPunctuation.FRENCH_MARKERS || SpokenPunctuation.isElided(it) || holds(it, FRENCH_NUMBERS) },
            "en" to words.count { it in SpokenPunctuation.ENGLISH_MARKERS || holds(it, ENGLISH_NUMBERS) },
            "de" to words.count { it in GERMAN_MARKERS },
            "pt" to words.count { it in PORTUGUESE_MARKERS },
            "es" to words.count { it in SPANISH_MARKERS },
            "it" to words.count { it in ITALIAN_MARKERS },
            "nl" to words.count { word ->
                word in DUTCH_MARKERS || word in DUTCH_NUMBERS || DUTCH_NUMBER_PARTS.any { it in word }
            },
        )
        val most = counts.values.max()
        return counts.filterValues { it == most }.keys.singleOrNull()
    }

    /** Whether [word] is one of [numbers], or a hyphenated one: « quatre-vingt-trois ». */
    private fun holds(word: String, numbers: Set<String>): Boolean =
        word in numbers || ('-' in word && word.split('-').any { it in numbers })
}
