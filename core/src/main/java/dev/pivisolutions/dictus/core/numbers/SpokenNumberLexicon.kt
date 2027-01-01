package dev.pivisolutions.dictus.core.numbers

/**
 * Every word list [SpokenNumbers] decides with, for one language. Port of iOS
 * `SpokenNumberLexicon`, the same lists.
 *
 * WHY tables and not a grammar: a word that is not in a table here is never touched, which keeps
 * the pass from the false positives of a full grammar (`plus` → `+`, « premier ministre » →
 * « 1ᵉʳ ministre »).
 *
 * All keys are lowercase, as the words are when they are looked up.
 */
internal class SpokenNumberLexicon(
    /** Zero to nine. */
    val units: Map<String, Long>,
    /** Ten to nineteen in English; ten to sixteen in French, where 17 to 19 are « dix-sept »… */
    val teens: Map<String, Long>,
    /** Twenty to ninety. */
    val tens: Map<String, Long>,
    val hundreds: Set<String>,
    val scales: Map<String, Long>,
    /** The word allowed inside a number: « vingt et un », "one hundred and five". */
    val joiner: String,
    /** The word between the two parts of a decimal. */
    val decimalMark: String,
    val decimalSeparator: String,
    /** Written between thousands from 10 000 up. */
    val thousandsSeparator: String,
    /**
     * Never converted when they make the whole number, whatever follows: the article, and a scale
     * word on its own (« Mille excuses », "a hundred people").
     */
    val neverAlone: Set<String>,
    /** Words after a number that make it a quantity worth writing in digits even below 13. */
    val unitWords: Set<String>,
    /**
     * Words that number what follows them: « numéro cinq » → « numéro 5 ». "n°" is listed as
     * written; the sentence reads it as the letter, then the degree sign.
     */
    val numberingWords: Set<String>,
    /** Word sequences after a number that are written as a symbol: « pour cent » → « % ». */
    val percentWords: List<List<String>>,
    /** How the percent sign follows the number. */
    val percentSign: String,
    /** In French a month after a day makes it a date; in English a month before one does. */
    val months: Set<String>,
    /** Empty in English, where a time is "two thirty". */
    val hourWords: Set<String>,
    /** Words after a time's minutes that make it a duration (« deux heures trente minutes »). */
    val durationWords: Set<String>,
    /** Phrases left in words even though they hold a number that would convert. */
    val idioms: List<Idiom>,
    /** « premier » before a month, in French only: « le premier décembre » → « le 1er décembre ». */
    val firstOfMonth: String?,
    /** English ordinals a date may use after its month: "December seventh" → "December 7". */
    val dayOrdinals: Map<String, Long>,
    /** English words before "two thirty" that make it a clock time. */
    val timePrefixes: Set<String>,
    /** English words after "May one" that make it a date at the start of a sentence too: "May one is a holiday". */
    val mayOneDateFollowers: Set<String>,
    /** Ordinals that can end a compound one: "twenty-first", « deux cent cinquantième ». */
    val ordinals: Map<String, Long>,
) {
    /** @param numberAt the index in [words] of its first number word. */
    class Idiom(val words: List<String>, val numberAt: Int)

    /** Whether [word] can be part of a number span, the joiner aside. */
    fun isNumberWord(word: String): Boolean =
        word in units || word in teens || word in tens || word in hundreds || word in scales

    companion object {
        fun of(language: SpokenNumbers.Language): SpokenNumberLexicon = when (language) {
            SpokenNumbers.Language.FRENCH -> FRENCH
            SpokenNumbers.Language.ENGLISH -> ENGLISH
        }

        val FRENCH = SpokenNumberLexicon(
            units = mapOf(
                "zéro" to 0L, "zero" to 0L, "un" to 1L, "une" to 1L, "deux" to 2L, "trois" to 3L, "quatre" to 4L,
                "cinq" to 5L, "six" to 6L, "sept" to 7L, "huit" to 8L, "neuf" to 9L,
            ),
            teens = mapOf("dix" to 10L, "onze" to 11L, "douze" to 12L, "treize" to 13L, "quatorze" to 14L, "quinze" to 15L, "seize" to 16L),
            tens = mapOf(
                "vingt" to 20L, "vingts" to 20L, "trente" to 30L, "quarante" to 40L, "cinquante" to 50L,
                "soixante" to 60L, "septante" to 70L, "huitante" to 80L, "octante" to 80L, "nonante" to 90L,
            ),
            hundreds = setOf("cent", "cents"),
            scales = mapOf(
                "mille" to 1_000L, "million" to 1_000_000L, "millions" to 1_000_000L,
                "milliard" to 1_000_000_000L, "milliards" to 1_000_000_000L,
            ),
            joiner = "et",
            decimalMark = "virgule",
            decimalSeparator = ",",
            thousandsSeparator = " ",
            // The plurals are Android only: iOS writes « des 1 millions de personnes ».
            neverAlone = setOf("un", "une", "mille", "million", "millions", "milliard", "milliards"),
            unitWords = setOf(
                "euro", "euros", "€", "centime", "centimes", "dollar", "dollars", "\$", "livre", "livres",
                "franc", "francs", "ans", "kilo", "kilos", "kg", "gramme", "grammes", "g", "litre", "litres",
                "km", "kilomètre", "kilomètres", "mètre", "mètres", "m", "centimètre", "centimètres", "cm",
                "millimètre", "millimètres", "mm", "degré", "degrés", "°", "heure", "heures",
            ),
            numberingWords = setOf("numéro", "n°", "issue", "pr", "page", "chapitre"),
            percentWords = listOf(listOf("pour", "cent"), listOf("pourcent"), listOf("pourcents")),
            percentSign = " %",
            months = setOf(
                "janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre",
                "octobre", "novembre", "décembre",
            ),
            hourWords = setOf("heure", "heures"),
            durationWords = setOf("minute", "minutes", "seconde", "secondes"),
            idioms = listOf(
                Idiom(listOf("cent", "fois"), numberAt = 0),
                Idiom(listOf("les", "cent", "pas"), numberAt = 1),
                Idiom(listOf("quatre", "cents", "coups"), numberAt = 0),
                Idiom(listOf("quatre", "cent", "coups"), numberAt = 0),
                Idiom(listOf("trente", "six", "chandelles"), numberAt = 0),
                Idiom(listOf("trente", "six", "mille"), numberAt = 0),
                Idiom(listOf("deux", "temps", "trois", "mouvements"), numberAt = 0),
                Idiom(listOf("trois", "mousquetaires"), numberAt = 0),
                Idiom(listOf("sept", "nains"), numberAt = 0),
                Idiom(listOf("quatre", "quarts"), numberAt = 0),
                // « se mettre sur son trente et un », with every possessive.
                Idiom(listOf("sur", "son", "trente", "et", "un"), numberAt = 2),
                Idiom(listOf("sur", "mon", "trente", "et", "un"), numberAt = 2),
                Idiom(listOf("sur", "ton", "trente", "et", "un"), numberAt = 2),
                Idiom(listOf("sur", "leur", "trente", "et", "un"), numberAt = 2),
                Idiom(listOf("sur", "notre", "trente", "et", "un"), numberAt = 2),
                Idiom(listOf("sur", "votre", "trente", "et", "un"), numberAt = 2),
            ),
            firstOfMonth = "premier",
            dayOrdinals = emptyMap(),
            timePrefixes = emptySet(),
            mayOneDateFollowers = emptySet(),
            // Not « premier », which counts what follows: « les vingt premiers clients ».
            ordinals = mapOf(
                "unième" to 1L, "deuxième" to 2L, "troisième" to 3L, "quatrième" to 4L, "cinquième" to 5L, "sixième" to 6L,
                "septième" to 7L, "huitième" to 8L, "neuvième" to 9L, "dixième" to 10L, "onzième" to 11L, "douzième" to 12L,
                "treizième" to 13L, "quatorzième" to 14L, "quinzième" to 15L, "seizième" to 16L, "vingtième" to 20L,
                "trentième" to 30L, "quarantième" to 40L, "cinquantième" to 50L, "soixantième" to 60L, "septantième" to 70L,
                "huitantième" to 80L, "octantième" to 80L, "nonantième" to 90L, "centième" to 100L, "millième" to 1_000L,
                "millionième" to 1_000_000L, "milliardième" to 1_000_000_000L,
            ),
        )

        private val ENGLISH_DAYS = mapOf(
            "first" to 1L, "second" to 2L, "third" to 3L, "fourth" to 4L, "fifth" to 5L, "sixth" to 6L, "seventh" to 7L,
            "eighth" to 8L, "ninth" to 9L, "tenth" to 10L, "eleventh" to 11L, "twelfth" to 12L, "thirteenth" to 13L,
            "fourteenth" to 14L, "fifteenth" to 15L, "sixteenth" to 16L, "seventeenth" to 17L, "eighteenth" to 18L,
            "nineteenth" to 19L, "twentieth" to 20L, "thirtieth" to 30L,
        )

        val ENGLISH = SpokenNumberLexicon(
            units = mapOf(
                "zero" to 0L, "one" to 1L, "two" to 2L, "three" to 3L, "four" to 4L, "five" to 5L, "six" to 6L,
                "seven" to 7L, "eight" to 8L, "nine" to 9L,
            ),
            teens = mapOf(
                "ten" to 10L, "eleven" to 11L, "twelve" to 12L, "thirteen" to 13L, "fourteen" to 14L, "fifteen" to 15L,
                "sixteen" to 16L, "seventeen" to 17L, "eighteen" to 18L, "nineteen" to 19L,
            ),
            tens = mapOf(
                "twenty" to 20L, "thirty" to 30L, "forty" to 40L, "fifty" to 50L, "sixty" to 60L, "seventy" to 70L,
                "eighty" to 80L, "ninety" to 90L,
            ),
            hundreds = setOf("hundred"),
            scales = mapOf("thousand" to 1_000L, "million" to 1_000_000L, "billion" to 1_000_000_000L),
            joiner = "and",
            decimalMark = "point",
            decimalSeparator = ".",
            thousandsSeparator = ",",
            neverAlone = setOf("one", "hundred", "thousand", "million", "billion"),
            unitWords = setOf(
                "dollar", "dollars", "\$", "euro", "euros", "€", "pound", "pounds", "cent", "cents",
                "kilo", "kilos", "kg", "gram", "grams", "kilometer", "kilometers", "km", "mile", "miles",
                "meter", "meters", "foot", "feet", "inch", "inches", "liter", "liters", "degree", "degrees", "°",
            ),
            numberingWords = setOf("number", "issue", "page", "chapter"),
            percentWords = listOf(listOf("percent"), listOf("per", "cent")),
            percentSign = "%",
            months = setOf(
                "january", "february", "march", "april", "may", "june", "july", "august", "september",
                "october", "november", "december",
            ),
            hourWords = emptySet(),
            durationWords = emptySet(),
            idioms = listOf(
                Idiom(listOf("twenty", "four", "seven"), numberAt = 0),
                Idiom(listOf("forty", "winks"), numberAt = 0),
                Idiom(listOf("sixty", "four", "thousand", "dollar"), numberAt = 0),
            ),
            firstOfMonth = null,
            dayOrdinals = ENGLISH_DAYS,
            timePrefixes = setOf("at", "to", "by", "around", "until", "till", "from", "before", "after", "since"),
            mayOneDateFollowers = setOf("to", "through", "until", "till", "and", "is", "was", "will"),
            ordinals = ENGLISH_DAYS + mapOf(
                "fortieth" to 40L, "fiftieth" to 50L, "sixtieth" to 60L, "seventieth" to 70L, "eightieth" to 80L,
                "ninetieth" to 90L, "hundredth" to 100L, "thousandth" to 1_000L, "millionth" to 1_000_000L,
                "billionth" to 1_000_000_000L,
            ),
        )
    }
}
