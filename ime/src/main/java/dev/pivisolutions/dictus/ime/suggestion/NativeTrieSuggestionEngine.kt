package dev.pivisolutions.dictus.ime.suggestion

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.bilingual.BilingualAutocorrectSetting
import dev.pivisolutions.dictus.ime.bilingual.BilingualCheck
import dev.pivisolutions.dictus.ime.bilingual.KeyboardLanguagePair
import dev.pivisolutions.dictus.ime.bilingual.LanguageEvidenceSource
import dev.pivisolutions.dictus.ime.bilingual.LanguageWindow
import dev.pivisolutions.dictus.ime.bilingual.TrieLanguageEvidence
import dev.pivisolutions.dictus.ime.bilingual.WordLanguageVote
import dev.pivisolutions.dictus.ime.input.CorrectionContext
import dev.pivisolutions.dictus.ime.input.CorrectionContextIdentity
import dev.pivisolutions.dictus.ime.input.CorrectionLanguageIdentity
import dev.pivisolutions.dictus.ime.language.KeyboardLayout
import dev.pivisolutions.dictus.ime.language.KeyboardLayoutPreference
import dev.pivisolutions.dictus.ime.language.KeyboardPreferenceResolver
import dev.pivisolutions.dictus.ime.language.LanguageProfile
import dev.pivisolutions.dictus.ime.language.SupportedLanguage
import dev.pivisolutions.dictus.ime.language.allowsElided
import dev.pivisolutions.dictus.ime.language.contextualSpelling
import dev.pivisolutions.dictus.ime.language.languageOverride
import dev.pivisolutions.dictus.ime.language.toNativeTrieLayout
import dev.pivisolutions.dictus.trie.KeyboardProximity
import dev.pivisolutions.dictus.trie.NativeTrie
import dev.pivisolutions.dictus.trie.TrieCorrection
import dev.pivisolutions.dictus.trie.TrieKeyboardLayout
import java.io.Closeable
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import timber.log.Timber

/** Narrow native handle contract. Unit tests inject this and never initialize JNI. */
interface NativeTrieHandle : Closeable {
    val hasNgram: Boolean
        get() = false

    fun wordExists(word: String): Boolean = false

    fun frequency(word: String): Int = 0

    fun maxFrequency(): Long = 0L

    fun complete(prefix: String, maxResults: Int): List<String>

    /** Correction candidates, best scored first, each with its edit cost and frequency. */
    fun correctionCandidates(
        word: String,
        maxEditDistance: Float = 2f,
        maxResults: Int,
    ): List<TrieCorrection>

    fun predictAfterWord(word: String, maxResults: Int): List<String> = emptyList()

    fun predictAfterWords(firstWord: String, secondWord: String, maxResults: Int): List<String> =
        emptyList()

    fun bigramScore(previousWord: String, word: String): Int = 0
}

/** Opens a fully loaded handle for one binary asset and keyboard layout. */
fun interface NativeTrieOpener {
    fun open(assetName: String, layout: TrieKeyboardLayout): NativeTrieHandle
}

/** Production JNI boundary, kept out of the engine's deterministic JVM tests. */
class AndroidNativeTrieOpener(private val context: Context) : NativeTrieOpener {
    override fun open(assetName: String, layout: TrieKeyboardLayout): NativeTrieHandle =
        NativeTrieHandleAdapter(NativeTrie.open(context, assetName, layout))

    private class NativeTrieHandleAdapter(private val trie: NativeTrie) : NativeTrieHandle {
        override val hasNgram: Boolean = trie.hasNgram

        override fun wordExists(word: String): Boolean = trie.wordExists(word)

        override fun frequency(word: String): Int = trie.frequency(word)

        override fun maxFrequency(): Long = trie.maxFrequency()

        override fun complete(prefix: String, maxResults: Int): List<String> =
            trie.complete(prefix, maxResults)

        override fun correctionCandidates(
            word: String,
            maxEditDistance: Float,
            maxResults: Int,
        ): List<TrieCorrection> = trie.correctionCandidates(word, maxEditDistance, maxResults)

        override fun predictAfterWord(word: String, maxResults: Int): List<String> =
            trie.predictAfterWord(word, maxResults).map { it.word }

        override fun predictAfterWords(
            firstWord: String,
            secondWord: String,
            maxResults: Int,
        ): List<String> = trie.predictAfterWords(firstWord, secondWord, maxResults).map { it.word }

        override fun bigramScore(previousWord: String, word: String): Int =
            trie.bigramScore(previousWord, word)

        override fun close() = trie.close()
    }
}

/**
 * Lifecycle-safe suggestion engine backed by one native mmap trie at a time.
 *
 * Opening happens off-thread. A generation token makes publication latest-wins even when an
 * opener ignores cancellation. Handle queries, activation swaps, and close share one lock so a
 * native handle cannot be destroyed while JNI is using it.
 */
class NativeTrieSuggestionEngine(
    private val dataStore: DataStore<Preferences>,
    private val coroutineScope: CoroutineScope,
    private val opener: NativeTrieOpener,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : SuggestionEngine, Closeable {
    enum class SuggestionMode { COMPLETION, PREDICTION }

    data class SuggestionResult(
        val requestId: Long,
        val mode: SuggestionMode,
        val input: String,
        val isKnownWord: Boolean,
        val knownInputDominance: Boolean,
        val primaryCorrection: String?,
        val suggestions: List<String>,
        val contextIdentity: CorrectionContextIdentity? = null,
        /**
         * Space's decision comes from a rule that answers before the spatial decoder, as iOS
         * `correctionProposal` (#1011): an app or brand name kept or recased ([CuratedNames]), the
         * words before choosing a spelling (`il ma` → `m'a`, `a` → `à`), an accent rule or a
         * contraction. Only the trie's own fuzzy reading is weighed against the decoder.
         */
        val ruleCorrection: Boolean = false,
        /**
         * The typed word is kept and [suggestions] are corrections offered for a tap only: no
         * slot is the one Space applies (iOS `.candidates`, #388).
         */
        val keepsTypedWord: Boolean = false,
        /**
         * The bilingual check's path for this word (#433), for the debug log: the language that read
         * it and the check's rule. Null while the check is off. Carries no word.
         */
        val bilingual: BilingualTrace? = null,
        /**
         * [primaryCorrection] is the profile's override (#509, iOS `languageOverride`): it is written
         * even over a learned word, as iOS reads the override before the user dictionary.
         */
        val languageOverride: Boolean = false,
    ) {
        /**
         * Space writes [primaryCorrection] in place of the typed word: the bar's row is iOS
         * `.corrections` (#458). A known word yields only to a dominant rule, as on Space.
         */
        val correctsTypedWord: Boolean
            get() = !keepsTypedWord && primaryCorrection != null && primaryCorrection != input &&
                (!isKnownWord || knownInputDominance)
    }
    /**
     * The English rules of #437: the pronoun's capital ([EnglishCapitalI]) and the context choice
     * ([EnglishContextChoice]).
     * [hostAddsCapitals] is false for a field without a cap flag; [pairs] is the English typing
     * model, null when it could not be mapped (only `wont` and the capital then apply).
     * [systemSpelling] is the system spell checker's cache ([SystemDictionaryWords], #456), null
     * when the rule is not asked.
     */
    data class EnglishRules(
        val hostAddsCapitals: Boolean,
        val pairs: EnglishContextChoice.WordPairs?,
        val systemSpelling: SystemSpelling? = null,
    ) {
        companion object {
            /**
             * The rules for a keyboard in [language]: on an English keyboard always, with no switch,
             * as iOS Release (`KeyboardFeatureSettings.alwaysOnInRelease`); null on any other.
             * [pairs] is read on an English keyboard only, so another keyboard never maps the English
             * model.
             */
            fun forKeyboard(
                language: SupportedLanguage,
                hostAddsCapitals: Boolean,
                pairs: () -> EnglishContextChoice.WordPairs?,
                systemSpelling: SystemSpelling? = null,
            ): EnglishRules? =
                if (language == SupportedLanguage.ENGLISH) EnglishRules(hostAddsCapitals, pairs(), systemSpelling) else null
        }
    }

    /**
     * The bilingual check's path for a word (#433): the language that read it, the check's rule on
     * it (null for none), and whether the other language of the pair has it as typed, which the
     * spatial decoder reads (iOS `otherLanguageKnowsWord`, `TextPredictionEngine.swift:738-747`).
     */
    data class BilingualTrace(
        val language: SupportedLanguage,
        val rule: BilingualCheck.Rule?,
        val otherKnowsWord: Boolean = false,
    )

    class Activation internal constructor(
        val language: SupportedLanguage,
        val profile: LanguageProfile,
        val layout: KeyboardLayout,
        internal val handle: NativeTrieHandle,
        internal val partner: Partner? = null,
    ) {
        val hasNgram: Boolean = handle.hasNgram

        /**
         * The language window of the pair (#433), which decides the language that corrects the word
         * and suggests the next one; null without a working partner. Read and pushed by the query
         * worker only, under its own monitor.
         */
        internal val window: LanguageWindow? = partner?.takeIf { it.other != null }
            ?.let { KeyboardLanguagePair.of(language) }
            ?.let(::LanguageWindow)

        /** [language]'s dictionary: the keyboard's own, or the partner's. */
        internal fun dictionary(language: SupportedLanguage): Dictionary {
            val partner = partner
            return if (partner == null || language == this.language) {
                Dictionary(this.language, profile, handle, partner?.active)
            } else {
                Dictionary(partner.language, partner.language.profile, partner.handle, partner.other)
            }
        }
    }

    /** One language's trie, profile and evidence, the keyboard's or the bilingual partner's (#433). */
    internal class Dictionary(
        val language: SupportedLanguage,
        val profile: LanguageProfile,
        val handle: NativeTrieHandle,
        val evidence: LanguageEvidenceSource?,
    )

    /**
     * The bilingual check's dictionaries (#433): the other language of the pair, opened while the
     * check is on ([setBilingualAutocorrect]) and the keyboard has a partner. [active] is the keyboard
     * language's evidence, [other] the partner's, null when its trie takes any letters for a word
     * ([BilingualCheck.isWorking]); the keyboard's language then decides alone.
     */
    internal class Partner(
        val language: SupportedLanguage,
        val handle: NativeTrieHandle,
        val active: LanguageEvidenceSource,
        val other: LanguageEvidenceSource?,
    )

    private data class RequestedActivation(
        val language: SupportedLanguage,
        val layout: KeyboardLayout,
        val bilingual: Boolean,
    )

    private data class SuggestionRequest(
        val generation: Long,
        val mode: SuggestionMode,
        val words: List<String>,
        val maxResults: Int,
        val context: CorrectionContext? = null,
        val textBeforeCursor: String? = null,
        val englishRules: EnglishRules? = null,
    ) {
        val input: String = words.joinToString(" ")
    }

    private val lock = Any()
    private val _activation = MutableStateFlow<Activation?>(null)
    val activation: StateFlow<Activation?> = _activation.asStateFlow()
    private val _suggestionResults = MutableStateFlow(
        SuggestionResult(
            0L,
            SuggestionMode.COMPLETION,
            "",
            isKnownWord = false,
            knownInputDominance = false,
            primaryCorrection = null,
            emptyList(),
        ),
    )
    val suggestionResults: StateFlow<SuggestionResult> = _suggestionResults.asStateFlow()

    val personalDictionary = PersonalDictionary(dataStore, coroutineScope)

    private var generation = 0L
    private var queryGeneration = 0L
    // Exactly one worker may enter JNI. While it is busy, CONFLATED retains only the newest
    // request, so cancellation-insensitive @Synchronized native calls cannot build a stale queue.
    private val queryRequests = Channel<SuggestionRequest>(Channel.CONFLATED)
    private val queryWorker: Job
    private var inFlightQueries = 0
    private val retiredHandles = mutableListOf<NativeTrieHandle>()
    private var closed = false
    private val preferenceJob: Job
    private val bilingualRequested = MutableStateFlow(false)
    // Words Space, a mark or Return ended, with the word before each, not yet voted into the
    // language window (#433). Filled on the main thread, drained by the query worker, under [lock];
    // emptied when a new activation replaces the window they were meant for.
    private val committedWords = ArrayDeque<Pair<String, String?>>()

    init {
        queryWorker = coroutineScope.launch(ioDispatcher) {
            for (request in queryRequests) {
                // A newer request may have replaced this one before the worker was scheduled.
                val current = synchronized(lock) {
                    !closed && request.generation == queryGeneration
                }
                if (!current) continue

                if (request.words.any(String::isBlank) || request.maxResults <= 0) {
                    publishIfCurrent(request, QueryResult(false, false, null, emptyList()))
                    continue
                }

                val result = when (request.mode) {
                    SuggestionMode.COMPLETION -> {
                        var trace: BilingualTrace? = null
                        query(
                            request.input, request.maxResults, request.context, request.textBeforeCursor,
                            request.englishRules,
                        ) { trace = it }.copy(bilingual = trace)
                    }
                    SuggestionMode.PREDICTION -> queryPredictions(request.words, request.maxResults)
                }
                publishIfCurrent(request, result)
            }
        }
        preferenceJob = coroutineScope.launch {
            dataStore.data
                .map { preferences ->
                    val language = KeyboardPreferenceResolver.language(
                        preferences[PreferenceKeys.KEYBOARD_LANGUAGE],
                    )
                    Triple(
                        language,
                        KeyboardLayoutPreference.layout(preferences, language),
                        BilingualAutocorrectSetting.partnerLanguage(preferences, language) != null,
                    )
                }
                .combine(bilingualRequested) { (language, layout, partnered), bilingual ->
                    RequestedActivation(language, layout, bilingual && partnered)
                }
                .distinctUntilChanged()
                .collect(::requestActivation)
        }
    }

    /**
     * Turns the bilingual check on or off (#433): on, a keyboard with a partner
     * ([BilingualAutocorrectSetting.partnerLanguage]) also opens the other language's dictionary, and
     * Space keeps a word that language has rather than correcting it into the keyboard language's.
     * The service passes [BilingualAutocorrectSetting.isRequested]. Off, no second dictionary is opened.
     */
    fun setBilingualAutocorrect(enabled: Boolean) {
        bilingualRequested.value = enabled
    }

    /**
     * A word Space, a punctuation mark or Return ended, as typed, and the word before it (#433): it
     * votes in the language window before the next lookup, as iOS's `BilingualKeyboard.commit` does at
     * each space (`BilingualAutocorrect.swift:203-212`). No dictionary is read here: the votes are
     * computed by the query worker, in order. Ignored while the bilingual check is off.
     */
    fun wordCommitted(word: String, previous: String?) {
        if (!bilingualRequested.value || word.isBlank()) return
        synchronized(lock) {
            if (!closed) committedWords.addLast(word to previous)
        }
    }

    private fun requestActivation(request: RequestedActivation) {
        val requestGeneration = synchronized(lock) {
            if (closed) return
            ++generation
        }
        // Do not use withContext here: prompt cancellation can discard a newly opened handle.
        // This non-suspending launch body always reaches publish-or-close after open returns.
        coroutineScope.launch(ioDispatcher) {
            val candidate = try {
                opener.open(
                    request.language.profile.nativeDictionaryAssetName,
                    request.layout.toNativeTrieLayout(),
                )
            } catch (error: Throwable) {
                if (error is CancellationException) throw error
                Timber.w(
                    error,
                    "Native keyboard dictionary activation failed: language=%s layout=%s",
                    request.language.code,
                    request.layout.persistedValue,
                )
                return@launch
            }
            val partner = if (request.bilingual) openPartner(request, candidate) else null

            var replaced: Activation? = null
            val accepted = synchronized(lock) {
                if (closed || requestGeneration != generation) {
                    false
                } else {
                    replaced = _activation.value
                    // The new activation's window starts in the keyboard's language: words ended under
                    // the old one do not vote in it (CodeRabbit on #468).
                    committedWords.clear()
                    _activation.value = Activation(
                        request.language,
                        request.language.profile,
                        request.layout,
                        candidate,
                        partner,
                    )
                    // A request already executing against the replaced handle must not publish
                    // after this language/layout becomes active.
                    queryGeneration++
                    true
                }
            }
            if (accepted) {
                replaced?.let(::closeOrRetire)
                Timber.d(
                    "Native keyboard dictionary activated: language=%s layout=%s ngram=%s partner=%s",
                    request.language.code,
                    request.layout.persistedValue,
                    candidate.hasNgram,
                    partner?.other?.language?.code,
                )
            } else {
                candidate.close()
                partner?.handle?.close()
            }
        }
    }

    /** The other language's dictionary for [request]'s pair, or null without a pair or when it fails to open. */
    private fun openPartner(request: RequestedActivation, active: NativeTrieHandle): Partner? {
        val pair = KeyboardLanguagePair.of(request.language) ?: return null
        val handle = try {
            opener.open(pair.secondary.profile.nativeDictionaryAssetName, request.layout.toNativeTrieLayout())
        } catch (error: Throwable) {
            if (error is CancellationException) throw error
            Timber.w(error, "Bilingual partner dictionary failed: language=%s", pair.secondary.code)
            return null
        }
        val other = TrieLanguageEvidence(pair.secondary, handle)
        return Partner(
            pair.secondary, handle, TrieLanguageEvidence(request.language, active), other.takeIf(BilingualCheck::isWorking),
        )
    }

    override fun getSuggestions(input: String, maxResults: Int): List<String> =
        query(input, maxResults).suggestions

    private data class QueryResult(
        val isKnownWord: Boolean,
        val knownInputDominance: Boolean,
        val primaryCorrection: String?,
        val suggestions: List<String>,
        val contextIdentity: CorrectionContextIdentity? = null,
        val ruleCorrection: Boolean = false,
        val keepsTypedWord: Boolean = false,
        val bilingual: BilingualTrace? = null,
        val languageOverride: Boolean = false,
    )

    private data class NativeQuery(
        val isKnownWord: Boolean,
        val contextualSpelling: String?,
        val profileCorrection: AccentCollapseCandidateSelector.Selection?,
        val contraction: String?,
        val completions: List<String>,
        val corrections: List<TrieCorrection>,
        val contextScores: Map<String, Int>,
        val contextIdentity: CorrectionContextIdentity?,
        /** The profile's override of the word (#509), written in iOS's case, not the typed case. */
        val languageOverride: String? = null,
    )

    private fun query(
        input: String,
        maxResults: Int,
        context: CorrectionContext? = null,
        textBeforeCursor: String? = null,
        englishRules: EnglishRules? = null,
        traceBilingual: (BilingualTrace) -> Unit = {},
    ): QueryResult {
        if (input.isBlank() || maxResults <= 0) return QueryResult(false, false, null, emptyList())
        // The letter before an apostrophe, a doubled elision, an acronym after one (#436), unless an
        // app or brand name decides (dictus-ios #1005).
        if (CuratedNames.decision(input) == null) {
            elisionLetterQuery(input, maxResults, context, textBeforeCursor)?.let { return it }
        }
        val candidateLimit = maxResults
            .coerceIn(1, MAX_NATIVE_RESULTS / CANDIDATE_MULTIPLIER) * CANDIDATE_MULTIPLIER
        val learned = personalDictionary.learnedWords.value
        val learnedKeys = learned.mapTo(mutableSetOf()) { it.canonicalLookupKey() }
        val live = synchronized(lock) {
            val live = if (closed) null else _activation.value
            if (live != null) inFlightQueries++
            live
        }
        // An app or brand name decides before any dictionary rule (dictus-ios #1005), and French
        // slang the list lacks is kept the same way (#435).
        val curated = CuratedNames.decision(input)
            ?: CuratedNames.Decision.Keep.takeIf { FrenchEverydayWords.keeps(input, live?.language) }
        // #433: the language window's language reads the word, once the word's own vote is in, as
        // iOS's Space decides it (`BilingualAutocorrect.swift:209-214`). The keyboard's otherwise.
        var active: Dictionary? = null
        val nativeQuery = if (live == null) {
            NativeQuery(false, null, null, null, emptyList(), emptyList(), emptyMap(), null)
        } else {
            try {
                val dictionary = live.dictionary(windowLanguage(live, input, textBeforeCursor))
                active = dictionary
                read(
                    dictionary.handle, dictionary.profile, CorrectionLanguageIdentity(live.language, live.layout),
                    input, curated, candidateLimit, context, textBeforeCursor, learnedKeys,
                )
            } finally {
                releaseQuery()
            }
        }
        val (
            isKnownWord, contextualSpelling, profileCorrection, contraction, completions, _, _, contextIdentity,
        ) = nativeQuery
        val normalizedInput = input.canonicalLookupKey()
        // Candidates come back in dictionary case; the user's capitals must survive (#224).
        val locale = active?.language?.let { Locale.forLanguageTag(it.code) } ?: Locale.ROOT
        if (curated != null) {
            // Kept as typed, or written in its own casing, which TypedCase must not undo: the
            // casing leads the bar's bold slot, and a known word (`whatsapp` in French) yields to it.
            val casing = (curated as? CuratedNames.Decision.Recase)?.casing
            val others = completions
                .filter { it.canonicalLookupKey() != normalizedInput }
                .map { TypedCase.applyTo(it, input, locale) }
            return QueryResult(
                isKnownWord = isKnownWord,
                knownInputDominance = casing != null,
                primaryCorrection = casing,
                suggestions = (listOfNotNull(casing) + others).take(maxResults),
                contextIdentity = contextIdentity,
                ruleCorrection = true,
            )
        }
        // A brand among the candidates is written in its casing, not the typed case (#404):
        // `whatsap` gives `WhatsApp`. Capitals stay capitals, as for a typed brand (`IPHONE`).
        val restoreCase = { word: String ->
            val typedCase = if (word == nativeQuery.languageOverride) word else TypedCase.applyTo(word, input, locale)
            (CuratedNames.decision(typedCase) as? CuratedNames.Decision.Recase)?.casing ?: typedCase
        }
        val (nativeCandidates, primaryCorrection, offered, ambiguousAccents, replacesKnownInput) =
            decide(nativeQuery, normalizedInput, learnedKeys, live?.language)
        // #433: the bilingual check, on what Space would write. A word of the pair's other language
        // stays as typed; a typo only the other language fixes, or both fix and the words before are
        // in the other language, takes the other language's fix.
        var otherKnowsWord = false
        val bilingual = if (live != null && textBeforeCursor != null) {
            val own = when {
                offered != null -> CorrectionProposal.Suggest(offered)
                primaryCorrection != null && (!isKnownWord || replacesKnownInput) ->
                    CorrectionProposal.Autocorrect(primaryCorrection, emptyList())
                else -> null
            }
            bilingualDecision(live, checkNotNull(active), input, textBeforeCursor, { otherKnowsWord = it; own }) { other ->
                otherProposal(live, other, input, curated, candidateLimit, context, textBeforeCursor, learnedKeys)
            }
        } else {
            null
        }
        if (live?.partner != null) active?.let { traceBilingual(BilingualTrace(it.language, bilingual?.rule, otherKnowsWord)) }
        val keptForPartner = bilingual?.rule?.keeps == true
        val partnerFix = bilingual?.takeIf {
            it.rule == BilingualCheck.Rule.OTHER_FIXES || it.rule == BilingualCheck.Rule.OTHER_BY_LEAN
        }?.proposal?.let { (it as? CorrectionProposal.Autocorrect)?.correction }
        // The English rules act on English's own decision only (iOS `BilingualKeyboard.commit`, #1104).
        val englishLive = englishRules?.takeIf {
            active?.language == SupportedLanguage.ENGLISH && !keptForPartner && partnerFix == null
        }
        // #456: a word the English list lacks is the system dictionary's before the trie's
        // (iOS `TextPredictionEngine.swift:544-549`, after the curated names and learned words).
        val systemVerdict = englishLive?.systemSpelling?.takeIf {
            !isKnownWord && normalizedInput !in learnedKeys &&
                contextualSpelling == null && profileCorrection == null && contraction == null
        }?.let { SystemDictionaryWords.verdict(input, it, englishLive.hostAddsCapitals) }
        // The English rules (#437) act on what Space would write, after every rule above: a known
        // `ill` the trie reads as `i'll` is the context choice's to change, not the trie's.
        val spaceWrites = when (systemVerdict) {
            null -> primaryCorrection?.takeIf { !isKnownWord || replacesKnownInput }?.let(restoreCase)
            SystemDictionaryWords.Verdict.Keep -> null
            is SystemDictionaryWords.Verdict.Spelling -> systemVerdict.word
        }
        val english = englishLive?.let { rules ->
            englishWritten(input, spaceWrites, offered != null && systemVerdict == null, textBeforeCursor, rules) {
                it !in learnedKeys
            }
        }
        if (english == null && systemVerdict == null && partnerFix == null && nativeCandidates.isEmpty() &&
            learned.isEmpty()
        ) {
            return QueryResult(isKnownWord, false, null, emptyList(), contextIdentity)
        }

        val prefixInput = normalizedInput.stripAccents()
        val seen = mutableSetOf(normalizedInput)
        val learnedPrefixWords = learned.asSequence()
            .filter { it.canonicalLookupKey().stripAccents().startsWith(prefixInput) }
            .filter { seen.add(it.canonicalLookupKey()) }
            .sortedWith(String.CASE_INSENSITIVE_ORDER)
            .toMutableList()
        val learnedNative = mutableListOf<String>()
        val normalNative = mutableListOf<String>()

        nativeCandidates.forEach { word ->
            val normalized = word.canonicalLookupKey()
            if (!seen.add(normalized)) return@forEach
            if (normalized in learnedKeys) learnedNative += word else normalNative += word
        }

        if (english != null) {
            return QueryResult(
                isKnownWord = isKnownWord,
                knownInputDominance = true,
                primaryCorrection = english,
                suggestions = (listOf(english) + (learnedPrefixWords + learnedNative + normalNative).map(restoreCase))
                    .distinctBy { it.canonicalLookupKey() }
                    .take(maxResults),
                contextIdentity = contextIdentity,
                ruleCorrection = true,
            )
        }
        if (systemVerdict != null) {
            // Kept, it reads as a word the list holds; capitalised, as a curated name's casing.
            // Both are the rule's answer, which the spatial decoder leaves alone.
            val spelling = (systemVerdict as? SystemDictionaryWords.Verdict.Spelling)?.word
            return QueryResult(
                isKnownWord = spelling == null,
                knownInputDominance = spelling != null,
                primaryCorrection = spelling,
                suggestions = (listOfNotNull(spelling) + (learnedPrefixWords + learnedNative + normalNative).map(restoreCase))
                    .distinctBy { it.canonicalLookupKey() }
                    .take(maxResults),
                contextIdentity = contextIdentity,
                ruleCorrection = true,
            )
        }
        if (partnerFix != null) {
            // Space writes the other language's fix, shown in the bar's bold slot. The bilingual
            // rule's answer, which the keyboard language's spatial decoder leaves alone, as on iOS.
            return QueryResult(
                isKnownWord = isKnownWord,
                knownInputDominance = false,
                primaryCorrection = partnerFix,
                suggestions = (listOf(partnerFix) + (learnedPrefixWords + learnedNative + normalNative).map(restoreCase))
                    .distinctBy { it.canonicalLookupKey() }
                    .take(maxResults),
                contextIdentity = contextIdentity,
                ruleCorrection = true,
            )
        }
        if (offered != null) {
            return QueryResult(
                isKnownWord = isKnownWord,
                knownInputDominance = profileCorrection?.knownInputDominance == true,
                primaryCorrection = null,
                suggestions = offered.take(maxResults).map(restoreCase),
                contextIdentity = contextIdentity,
                keepsTypedWord = true,
                // Two accented spellings keep the typed word: the accent rule's answer (#388).
                ruleCorrection = ambiguousAccents != null,
            )
        }
        if (keptForPartner) {
            // The typed word stays and the bar offers the keyboard language's readings, none bold.
            // The bilingual rule's answer, which the spatial decoder leaves alone, as on iOS.
            return QueryResult(
                isKnownWord = isKnownWord,
                knownInputDominance = false,
                primaryCorrection = null,
                suggestions = (learnedPrefixWords + learnedNative + normalNative)
                    .take(maxResults)
                    .map(restoreCase),
                contextIdentity = contextIdentity,
                ruleCorrection = true,
                keepsTypedWord = true,
            )
        }
        return QueryResult(
            isKnownWord = isKnownWord,
            knownInputDominance = replacesKnownInput,
            primaryCorrection = primaryCorrection?.let(restoreCase),
            suggestions = (learnedPrefixWords + learnedNative + normalNative)
                .take(maxResults)
                .map(restoreCase),
            contextIdentity = contextIdentity,
            ruleCorrection = contextualSpelling != null || profileCorrection != null || contraction != null,
            languageOverride = primaryCorrection != null && primaryCorrection == nativeQuery.languageOverride,
        )
    }

    /** [ElisionLetterCorrection]'s decision as a [QueryResult], or null to run the usual query. */
    private fun elisionLetterQuery(
        input: String,
        maxResults: Int,
        context: CorrectionContext?,
        textBeforeCursor: String?,
    ): QueryResult? {
        val live = synchronized(lock) { if (closed) null else _activation.value } ?: return null
        val proximity by lazy { KeyboardProximity.costTable(live.layout.toNativeTrieLayout()) }
        // The words before choose between readings, so the result is only as current as they
        // are: their identity is published even when every reading is a known word.
        val usableContext = context?.takeIf {
            it.currentWord == input &&
                it.identity.language == CorrectionLanguageIdentity(live.language, live.layout)
        }
        var contextIdentity: CorrectionContextIdentity? = usableContext?.identity
        val lookup = object : ElisionLetterCorrection.Lookup {
            override fun wordExists(word: String) = withHandle(live) { it.knowsWord(word) } == true

            override fun bigramScore(previousWord: String, word: String) =
                withHandle(live) { it.bigramScore(previousWord, word) } ?: 0

            // The reading is checked as if it had been typed: same words before, same rules.
            override fun check(word: String): ElisionLetterCorrection.Checked {
                val result = query(word, maxResults, usableContext?.copy(currentWord = word), textBeforeCursor)
                contextIdentity = contextIdentity ?: result.contextIdentity
                return ElisionLetterCorrection.Checked(
                    correction = result.primaryCorrection.takeUnless {
                        result.isKnownWord && !result.knownInputDominance
                    },
                    isKnownWord = result.isKnownWord,
                    suggestions = result.suggestions,
                )
            }
        }
        val decision = ElisionLetterCorrection.decide(
            input = input,
            profile = live.profile,
            previousWord = usableContext?.previousWord,
            cost = { typed, elision -> proximity.cost(typed, elision) },
            lookup = lookup,
        ) ?: return null
        return when (decision) {
            ElisionLetterCorrection.Decision.Keep ->
                QueryResult(isKnownWord = true, false, null, emptyList(), ruleCorrection = true)
            is ElisionLetterCorrection.Decision.Correct -> QueryResult(
                isKnownWord = false,
                knownInputDominance = false,
                primaryCorrection = decision.correction,
                suggestions = decision.suggestions.take(maxResults),
                contextIdentity = contextIdentity,
                ruleCorrection = true,
            )
        }
    }

    /** Runs [block] on [live]'s handle unless it was closed meanwhile; null then. */
    private fun <T> withHandle(live: Activation, block: (NativeTrieHandle) -> T): T? {
        val current = synchronized(lock) {
            (!closed && _activation.value === live).also { if (it) inFlightQueries++ }
        }
        if (!current) return null
        return try {
            block(live.handle)
        } finally {
            releaseQuery()
        }
    }

    /** The keyboard dictionary's decision on a [NativeQuery]: what the bar offers and what Space writes. */
    private data class Reading(
        val nativeCandidates: List<String>,
        val primaryCorrection: String?,
        val offered: List<String>?,
        val ambiguousAccents: List<String>?,
        val replacesKnownInput: Boolean,
    )

    private fun decide(
        nativeQuery: NativeQuery,
        normalizedInput: String,
        learnedKeys: Set<String>,
        keyboardLanguage: SupportedLanguage?,
    ): Reading {
        val (
            isKnownWord, contextualSpelling, profileCorrection, contraction, completions, corrections, contextScores,
        ) = nativeQuery
        val rankingCandidates = corrections.map {
            val key = it.word.canonicalLookupKey()
            CorrectionCandidate(key, it.cost.toDouble(), it.frequency, contextScores[key]?.coerceAtLeast(0) ?: 0)
        }
        // A long unknown word is not replaced by a far-fetched correction (#435): `kiffe` stays.
        val trieDecision = FrenchEverydayWords.applied(
            CorrectionRanking.decide(rankingCandidates), rankingCandidates, normalizedInput, keyboardLanguage,
        )
        // Two accented spellings of the same letters, equally likely (#388, iOS #997): `reserve`
        // is `réserve` or `réservé`. Keep what was typed, offer both.
        val ambiguousAccents = profileCorrection?.let {
            CorrectionRanking.ambiguousAccentSpellings(normalizedInput, rankingCandidates)
        }
        val nativeCandidates = listOfNotNull(contextualSpelling) + rerank(
            listOfNotNull(profileCorrection?.word, contraction) + completions + trieDecision.ranked,
            contextScores,
        )
        val primaryCorrection = contextualSpelling ?: when {
            ambiguousAccents != null -> null
            else -> profileCorrection?.word ?: contraction ?: trieDecision.replacement
        }
        // A word Space keeps although the trie has readings for it: the bar offers them, none
        // bold. A learned or known input is a word, not a typo, and keeps its completions.
        val offered = when {
            normalizedInput in learnedKeys -> null
            contextualSpelling != null -> null
            ambiguousAccents != null -> ambiguousAccents
            isKnownWord || profileCorrection != null || contraction != null -> null
            else -> (trieDecision.proposal as? CorrectionProposal.Suggest)?.words
        }
        // A known word yields only to these rules: Space ignores the trie's other readings of it.
        val replacesKnownInput = contextualSpelling != null || profileCorrection?.knownInputDominance == true
        return Reading(nativeCandidates, primaryCorrection, offered, ambiguousAccents, replacesKnownInput)
    }

    /**
     * The bilingual check (iOS `BilingualCheck.decide`, #433) on [own], the proposal of [active] (the
     * window's language) for [input], or null when the check is off or the activation changed since
     * [live] was read. [theirs] reads the other language's proposal, asked only when the check needs
     * it (iOS `BilingualKeyboard.decide`, `BilingualAutocorrect.swift:331-372`).
     */
    private fun bilingualDecision(
        live: Activation,
        active: Dictionary,
        input: String,
        before: String,
        own: (otherKnowsWord: Boolean) -> CorrectionProposal?,
        theirs: (Dictionary) -> CorrectionProposal?,
    ): BilingualCheck.Decision? {
        val partner = live.partner ?: return null
        val activeEvidence = active.evidence ?: return null
        val other = live.dictionary(if (active.language == live.language) partner.language else live.language)
        val current = synchronized(lock) {
            (!closed && _activation.value === live).also { if (it) inFlightQueries++ }
        }
        if (!current) return null
        return try {
            BilingualCheck.decide(
                input, before, activeEvidence, other.evidence,
                own = own,
                theirs = { theirs(other) },
            )
        } finally {
            releaseQuery()
        }
    }

    /**
     * The other language's own proposal for [input], read as the active dictionary reads it ([read],
     * [decide]) on [other]'s trie, in the typed case. iOS asks the other engine the same way
     * (`BilingualAutocorrect.swift:356-361`); the spatial decoder's taps are not passed here. The
     * caller holds an in-flight query on [live].
     */
    private fun otherProposal(
        live: Activation,
        other: Dictionary,
        input: String,
        curated: CuratedNames.Decision?,
        candidateLimit: Int,
        context: CorrectionContext?,
        textBeforeCursor: String,
        learnedKeys: Set<String>,
    ): CorrectionProposal? {
        val nativeQuery = read(
            other.handle, other.profile, CorrectionLanguageIdentity(live.language, live.layout), input,
            curated, candidateLimit, context, textBeforeCursor, learnedKeys,
        )
        val reading = decide(nativeQuery, input.canonicalLookupKey(), learnedKeys, live.language)
        val locale = Locale.forLanguageTag(other.language.code)
        val restoreCase = { word: String ->
            val typedCase = if (word == nativeQuery.languageOverride) word else TypedCase.applyTo(word, input, locale)
            (CuratedNames.decision(typedCase) as? CuratedNames.Decision.Recase)?.casing ?: typedCase
        }
        return when {
            reading.offered != null -> CorrectionProposal.Suggest(reading.offered.map(restoreCase))
            reading.primaryCorrection != null && (!nativeQuery.isKnownWord || reading.replacesKnownInput) ->
                CorrectionProposal.Autocorrect(restoreCase(reading.primaryCorrection), emptyList())
            else -> null
        }
    }

    /**
     * The language that reads [input] (#433): the window's, once the words Space ended since the
     * last lookup have voted ([wordCommitted]) and then [input]'s own vote, which a Space would push
     * before deciding it. The keyboard's language without a window. The vote of [input] is read only
     * when it could flip the window ([LanguageWindow.mayFlip]). The caller holds an in-flight query.
     */
    private fun windowLanguage(live: Activation, input: String, textBeforeCursor: String?): SupportedLanguage {
        val committed = synchronized(lock) { committedWords.toList().also { committedWords.clear() } }
        val window = live.window ?: return live.language
        val partner = checkNotNull(live.partner)
        val secondary = checkNotNull(partner.other)
        return synchronized(window) {
            for ((word, previous) in committed) {
                val before = window.language
                window.push(WordLanguageVote.vote(word, previous, partner.active, secondary))
                if (window.language != before) Timber.d("Bilingual window: %s -> %s", before.code, window.language.code)
            }
            val before = textBeforeCursor?.takeIf { it.endsWith(input) }
            if (before == null || !window.mayFlip()) {
                window.language
            } else {
                val previous = WordLanguageVote.previousWord(before.dropLast(input.length))
                window.languageAfter(WordLanguageVote.vote(input, previous, partner.active, secondary))
            }
        }
    }

    /**
     * One dictionary's reading of [input]: whether it knows it, its rule corrections, completions and
     * scored corrections. The keyboard's dictionary for the bar and Space, and the bilingual
     * partner's for its own proposal (#433). [contextLanguage] is the keyboard's language and
     * layout, which [context] must have been read for. The caller holds an in-flight query.
     */
    private fun read(
        handle: NativeTrieHandle,
        profile: LanguageProfile,
        contextLanguage: CorrectionLanguageIdentity,
        input: String,
        curated: CuratedNames.Decision?,
        candidateLimit: Int,
        context: CorrectionContext?,
        textBeforeCursor: String?,
        learnedKeys: Set<String>,
    ): NativeQuery {
        // After an elision only the word can be misspelled: `j'ai` is checked as `ai`, and
        // the prefix is put back on each candidate (iOS AOSPTrieEngine.spellCheck). A word
        // the dictionary holds whole (`aujourd'hui`) and a prefix that is not an elision
        // (`din't`, which must still reach `don't`) are checked whole, as before.
        val isWholeWordKnown = handle.knowsWord(input)
        val elision = if (isWholeWordKnown) null else ElidedWord.of(input, profile)
        val isKnownWord = isWholeWordKnown ||
            elision?.word?.takeIf(String::isNotEmpty)?.let(handle::knowsWord) == true
        // Both spellings are dictionary words (`a` / `à`, `ma` / `m'a`), so only the words
        // before can choose; the choice is applied although the typed word is known.
        // Then the profile's overrides, read before the trie and the learned words as iOS
        // `languageOverride` (#509): `dont` is in the English list, yet it is always `don't`.
        val languageOverride = profile.languageOverride(input)
        val contextualSpelling = textBeforeCursor?.let { profile.contextualSpelling(input, it) }
            ?: languageOverride
        val profileCorrection = if (curated != null) null else AccentCollapseCandidateSelector.select(
            input = input,
            profile = profile,
            inputKnown = isKnownWord,
            maxRawFrequency = handle.maxFrequency(),
        ) { word ->
            if (handle.wordExists(word)) {
                AccentCollapseCandidateSelector.WordFrequency(handle.frequency(word))
            } else {
                null
            }
        }
        // A missing apostrophe is an insertion, so the fuzzy corrector has no reason to
        // prefer `c'est` over any other neighbour of `cest`. The expansion is exact —
        // a declared prefix plus a word already in the dictionary — so it is resolved
        // here and ranked above the fuzzy candidates.
        val contraction = if (isKnownWord || curated != null) {
            null
        } else {
            ContractionExpander.expand(
                word = input,
                profile = profile,
                accentedForm = { suffix ->
                    AccentCollapseCandidateSelector.select(
                        input = suffix,
                        profile = profile,
                        inputKnown = false,
                        maxRawFrequency = handle.maxFrequency(),
                    ) { word ->
                        if (handle.wordExists(word)) {
                            AccentCollapseCandidateSelector.WordFrequency(handle.frequency(word))
                        } else {
                            null
                        }
                    }?.word
                },
            ) { word -> handle.wordExists(word) }
        }
        val completions = handle.complete(input, candidateLimit)
        // Ten, not the bar's six: the word meant can sit sixth (`morning` for `irning`),
        // and it has to be there for context to lift it (iOS #997).
        val normalized = input.canonicalLookupKey()
        val corrections = if (curated != null) {
            emptyList()
        } else {
            when {
                elision == null ->
                    handle.correctionCandidates(input, MAX_EDIT_DISTANCE, RANKED_CORRECTIONS)
                elision.word.isEmpty() -> emptyList()
                else -> handle
                    .correctionCandidates(elision.word, MAX_EDIT_DISTANCE, RANKED_CORRECTIONS)
                    .filter { profile.allowsElided(it.word, elision.prefix) }
                    .map { it.copy(word = elision.prefix + it.word) }
            }.filter { it.word.canonicalLookupKey() != normalized }
        }
        val usableContext = context?.takeIf {
            !isKnownWord &&
                it.currentWord == input &&
                handle.hasNgram &&
                it.identity.language == contextLanguage
        }
        val scores = if (usableContext == null) {
            emptyMap()
        } else {
            (completions + corrections.map { it.word })
                .distinctBy { it.canonicalLookupKey() }
                .associate { word ->
                    val key = word.canonicalLookupKey()
                    key to if (key in learnedKeys) {
                        0
                    } else {
                        handle.bigramScore(usableContext.previousWord, word)
                    }
                }
        }
        return NativeQuery(
            isKnownWord,
            contextualSpelling,
            profileCorrection,
            contraction,
            completions,
            corrections,
            scores,
            usableContext?.identity,
            languageOverride,
        )
    }

    /**
     * What Space writes for [input] under the English rules (#437), or null to leave [decided],
     * the engine's correction in the case Space writes it. The context choice first, on a word
     * the engine keeps (iOS `DictusKeyboardBridge`: `contractionChoice` after
     * `correctionProposal`), then the pronoun's capital on whatever Space writes.
     */
    private fun englishWritten(
        input: String,
        decided: String?,
        offersOnly: Boolean,
        textBeforeCursor: String?,
        rules: EnglishRules,
        mayChange: (String) -> Boolean,
    ): String? {
        val chosen = if (decided == null && textBeforeCursor?.endsWith(input) == true) {
            EnglishContextChoice.chosen(input, textBeforeCursor, rules.pairs, rules.hostAddsCapitals, mayChange)
        } else {
            null
        }
        // The group's own spelling carries the pronoun's capital (`I'd`), or none in a field that adds none.
        if (chosen != null) return chosen
        if (!mayChange(input.canonicalLookupKey())) return null
        return EnglishCapitalI.written(input, decided, offersOnly, rules.hostAddsCapitals)
    }

    /** A word split after its elision: [prefix] keeps the apostrophe, `l'` in `l'homme`. */
    private data class ElidedWord(val prefix: String, val word: String) {
        companion object {
            /** Null unless everything up to the last apostrophe is one of [profile]'s elisions. */
            fun of(input: String, profile: LanguageProfile): ElidedWord? {
                val prefixes = profile.elisionOnset?.prefixes ?: return null
                val apostrophe = input.indexOfLast { it == '\'' || it == '’' }
                if (apostrophe < 0) return null
                val prefix = input.substring(0, apostrophe + 1)
                if (prefix.lowercase(Locale.ROOT).replace('’', '\'') !in prefixes) return null
                return ElidedWord(prefix, input.substring(apostrophe + 1))
            }
        }
    }

    /** A context score may improve a candidate by fewer than two original rank positions. */
    private fun rerank(candidates: List<String>, scores: Map<String, Int>): List<String> {
        if (scores.values.none { it > 0 }) return candidates
        return candidates.withIndex().sortedWith(
            compareBy<IndexedValue<String>> {
                val score = scores[it.value.canonicalLookupKey()]?.coerceAtLeast(0) ?: 0
                it.index - MAX_CONTEXT_RANK_BOOST * score.toDouble() / (score + CONTEXT_SCORE_SCALE)
            }.thenBy { it.index },
        ).map { it.value }
    }

    private fun queryPredictions(words: List<String>, maxResults: Int): QueryResult {
        if (words.size !in 1..2 || maxResults <= 0) {
            return QueryResult(false, false, null, emptyList())
        }
        val limit = maxResults.coerceIn(1, MAX_PREDICTION_RESULTS)
        val live = synchronized(lock) {
            val live = if (closed) null else _activation.value?.takeIf { it.hasNgram }
            if (live != null) inFlightQueries++
            live
        } ?: return QueryResult(false, false, null, emptyList())
        val predictions = try {
            // #433: the window's language predicts the next word (iOS `typingEngine`), when it has n-grams.
            val handle = live.dictionary(windowLanguage(live, "", null)).handle.takeIf { it.hasNgram } ?: live.handle
            val seen = mutableSetOf<String>()
            val result = mutableListOf<String>()
            if (words.size == 2) {
                handle.predictAfterWords(words[0], words[1], limit).forEach { word ->
                    if (seen.add(word.canonicalLookupKey())) result += word
                }
            }
            if (result.size < limit) {
                handle.predictAfterWord(words.last(), limit).forEach { word ->
                    if (seen.add(word.canonicalLookupKey())) result += word
                }
            }
            result.take(limit)
        } finally {
            releaseQuery()
        }
        return QueryResult(false, false, null, predictions)
    }

    /**
     * Conflates rapid input into a single latest-wins worker. At most the currently executing
     * native query can become stale; queued stale requests are discarded before entering JNI.
     */
    fun requestSuggestions(
        input: String,
        maxResults: Int = 3,
        context: CorrectionContext? = null,
        textBeforeCursor: String? = null,
        englishRules: EnglishRules? = null,
    ): Long? {
        return synchronized(lock) {
            if (closed) return@synchronized null
            val request = SuggestionRequest(
                ++queryGeneration,
                SuggestionMode.COMPLETION,
                listOf(input),
                maxResults,
                context,
                textBeforeCursor,
                englishRules,
            )
            // Sending under the generation lock preserves ordering even for concurrent callers.
            check(queryRequests.trySend(request).isSuccess)
            request.generation
        }
    }

    /** Requests bounded trigram predictions with bigram backoff. */
    fun requestPredictions(words: List<String>, maxResults: Int = 3): Long? = synchronized(lock) {
        if (closed) return@synchronized null
        require(words.size in 1..2)
        val request = SuggestionRequest(
            ++queryGeneration,
            SuggestionMode.PREDICTION,
            words.toList(),
            maxResults,
        )
        check(queryRequests.trySend(request).isSuccess)
        request.generation
    }

    /** Invalidates queued and in-flight work even when native cancellation is ignored. */
    fun invalidateSuggestions() {
        synchronized(lock) {
            if (!closed) queryGeneration++
        }
    }

    private fun publishIfCurrent(request: SuggestionRequest, result: QueryResult) {
        synchronized(lock) {
            if (!closed && request.generation == queryGeneration) {
                _suggestionResults.value = SuggestionResult(
                    requestId = request.generation,
                    mode = request.mode,
                    input = request.input,
                    isKnownWord = result.isKnownWord,
                    knownInputDominance = result.knownInputDominance,
                    primaryCorrection = result.primaryCorrection,
                    suggestions = result.suggestions,
                    contextIdentity = result.contextIdentity,
                    ruleCorrection = result.ruleCorrection,
                    keepsTypedWord = result.keepsTypedWord,
                    bilingual = result.bilingual,
                    languageOverride = result.languageOverride,
                )
            }
        }
    }

    override fun close() {
        val activation = synchronized(lock) {
            if (closed) return
            closed = true
            generation++
            queryGeneration++
            queryRequests.close()
            _activation.value.also { _activation.value = null }
        }
        preferenceJob.cancel()
        queryWorker.cancel()
        activation?.let(::closeOrRetire)
    }

    private fun closeOrRetire(activation: Activation) {
        val handles = listOfNotNull(activation.handle, activation.partner?.handle)
        val closeNow = synchronized(lock) {
            if (inFlightQueries == 0) true else {
                retiredHandles += handles
                false
            }
        }
        if (closeNow) handles.forEach(NativeTrieHandle::close)
    }

    private fun releaseQuery() {
        val handles = synchronized(lock) {
            check(inFlightQueries > 0)
            inFlightQueries--
            if (inFlightQueries == 0) retiredHandles.toList().also { retiredHandles.clear() }
            else emptyList()
        }
        handles.forEach(NativeTrieHandle::close)
    }

    private fun String.stripAccents(): String =
        Normalizer.normalize(this, Normalizer.Form.NFD).replace(COMBINING_DIACRITICALS, "")

    private fun String.canonicalLookupKey(): String =
        Normalizer.normalize(this, Normalizer.Form.NFC).lowercase(Locale.ROOT)

    private companion object {
        val COMBINING_DIACRITICALS = Regex("\\p{InCombiningDiacriticalMarks}+")
        const val CANDIDATE_MULTIPLIER = 2
        const val MAX_NATIVE_RESULTS = 20
        const val MAX_EDIT_DISTANCE = 2f
        const val RANKED_CORRECTIONS = 10
        const val MAX_PREDICTION_RESULTS = 3
        const val MAX_CONTEXT_RANK_BOOST = 2.0
        const val CONTEXT_SCORE_SCALE = 1_000.0
    }
}
