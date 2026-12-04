package dev.pivisolutions.dictus.ime.suggestion

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.pivisolutions.dictus.core.preferences.PreferenceKeys
import dev.pivisolutions.dictus.ime.bilingual.BilingualCheck
import dev.pivisolutions.dictus.ime.bilingual.KeyboardLanguagePair
import dev.pivisolutions.dictus.ime.bilingual.LanguageEvidenceSource
import dev.pivisolutions.dictus.ime.bilingual.TrieLanguageEvidence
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
import dev.pivisolutions.dictus.ime.language.toNativeTrieLayout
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
     * The English rules of #437, on while their debug switch is ([PreferenceKeys.DEBUG_ENGLISH_RULES]):
     * the pronoun's capital ([EnglishCapitalI]) and the context choice ([EnglishContextChoice]).
     * [hostAddsCapitals] is false for a field without a cap flag; [pairs] is the English typing
     * model, null when it could not be mapped (only `wont` and the capital then apply).
     * [systemSpelling] is the system spell checker's cache ([SystemDictionaryWords], #456), null
     * when the rule is not asked.
     */
    data class EnglishRules(
        val hostAddsCapitals: Boolean,
        val pairs: EnglishContextChoice.WordPairs?,
        val systemSpelling: SystemSpelling? = null,
    )

    class Activation internal constructor(
        val language: SupportedLanguage,
        val profile: LanguageProfile,
        val layout: KeyboardLayout,
        internal val handle: NativeTrieHandle,
        internal val partner: Partner? = null,
    ) {
        val hasNgram: Boolean = handle.hasNgram
    }

    /**
     * The bilingual check's dictionaries (#433): the other language of the pair, opened while its
     * debug switch is on ([setBilingualAutocorrect]). [other] is null when its trie takes any letters
     * for a word ([BilingualCheck.isWorking]); the active language then decides alone.
     */
    internal class Partner(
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
                    SuggestionMode.COMPLETION ->
                        query(
                            request.input, request.maxResults, request.context, request.textBeforeCursor,
                            request.englishRules,
                        )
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
                    language to KeyboardLayoutPreference.layout(preferences, language)
                }
                .combine(bilingualRequested) { (language, layout), bilingual ->
                    RequestedActivation(language, layout, bilingual)
                }
                .distinctUntilChanged()
                .collect(::requestActivation)
        }
    }

    /**
     * Turns the bilingual check on or off (#433): on, a French or English keyboard also opens the
     * other language's dictionary, and Space keeps a word that language has rather than correcting
     * it into the keyboard language's. The service passes its debug switch
     * ([PreferenceKeys.DEBUG_BILINGUAL_AUTOCORRECT]). Off, no second dictionary is opened.
     */
    fun setBilingualAutocorrect(enabled: Boolean) {
        bilingualRequested.value = enabled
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
        return Partner(handle, TrieLanguageEvidence(request.language, active), other.takeIf(BilingualCheck::isWorking))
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
    )

    private fun query(
        input: String,
        maxResults: Int,
        context: CorrectionContext? = null,
        textBeforeCursor: String? = null,
        englishRules: EnglishRules? = null,
    ): QueryResult {
        if (input.isBlank() || maxResults <= 0) return QueryResult(false, false, null, emptyList())
        // An app or brand name decides before any dictionary rule (dictus-ios #1005).
        val curated = CuratedNames.decision(input)
        val candidateLimit = maxResults
            .coerceIn(1, MAX_NATIVE_RESULTS / CANDIDATE_MULTIPLIER) * CANDIDATE_MULTIPLIER
        val learned = personalDictionary.learnedWords.value
        val learnedKeys = learned.mapTo(mutableSetOf()) { it.canonicalLookupKey() }
        val live = synchronized(lock) {
            val live = if (closed) null else _activation.value
            if (live != null) inFlightQueries++
            live
        }
        val nativeQuery = if (live == null) {
            NativeQuery(false, null, null, null, emptyList(), emptyList(), emptyMap(), null)
        } else {
            try {
                // After an elision only the word can be misspelled: `j'ai` is checked as `ai`, and
                // the prefix is put back on each candidate (iOS AOSPTrieEngine.spellCheck). A word
                // the dictionary holds whole (`aujourd'hui`) and a prefix that is not an elision
                // (`din't`, which must still reach `don't`) are checked whole, as before.
                val isWholeWordKnown = live.handle.knowsWord(input)
                val elision = if (isWholeWordKnown) null else ElidedWord.of(input, live.profile)
                val isKnownWord = isWholeWordKnown ||
                    elision?.word?.takeIf(String::isNotEmpty)?.let(live.handle::knowsWord) == true
                // Both spellings are dictionary words (`a` / `à`, `ma` / `m'a`), so only the words
                // before can choose; the choice is applied although the typed word is known.
                val contextualSpelling = textBeforeCursor?.let { live.profile.contextualSpelling(input, it) }
                val profileCorrection = if (curated != null) null else AccentCollapseCandidateSelector.select(
                    input = input,
                    profile = live.profile,
                    inputKnown = isKnownWord,
                    maxRawFrequency = live.handle.maxFrequency(),
                ) { word ->
                    if (live.handle.wordExists(word)) {
                        AccentCollapseCandidateSelector.WordFrequency(live.handle.frequency(word))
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
                        profile = live.profile,
                        accentedForm = { suffix ->
                            AccentCollapseCandidateSelector.select(
                                input = suffix,
                                profile = live.profile,
                                inputKnown = false,
                                maxRawFrequency = live.handle.maxFrequency(),
                            ) { word ->
                                if (live.handle.wordExists(word)) {
                                    AccentCollapseCandidateSelector.WordFrequency(live.handle.frequency(word))
                                } else {
                                    null
                                }
                            }?.word
                        },
                    ) { word -> live.handle.wordExists(word) }
                }
                val completions = live.handle.complete(input, candidateLimit)
                // Ten, not the bar's six: the word meant can sit sixth (`morning` for `irning`),
                // and it has to be there for context to lift it (iOS #997).
                val normalized = input.canonicalLookupKey()
                val corrections = if (curated != null) {
                    emptyList()
                } else {
                    when {
                        elision == null ->
                            live.handle.correctionCandidates(input, MAX_EDIT_DISTANCE, RANKED_CORRECTIONS)
                        elision.word.isEmpty() -> emptyList()
                        else -> live.handle
                            .correctionCandidates(elision.word, MAX_EDIT_DISTANCE, RANKED_CORRECTIONS)
                            .filter { live.profile.allowsElided(it.word, elision.prefix) }
                            .map { it.copy(word = elision.prefix + it.word) }
                    }.filter { it.word.canonicalLookupKey() != normalized }
                }
                val usableContext = context?.takeIf {
                    !isKnownWord &&
                        it.currentWord == input &&
                        live.hasNgram &&
                        it.identity.language == CorrectionLanguageIdentity(live.language, live.layout)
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
                                live.handle.bigramScore(usableContext.previousWord, word)
                            }
                        }
                }
                NativeQuery(
                    isKnownWord,
                    contextualSpelling,
                    profileCorrection,
                    contraction,
                    completions,
                    corrections,
                    scores,
                    usableContext?.identity,
                )
            } finally {
                releaseQuery()
            }
        }
        val (
            isKnownWord, contextualSpelling, profileCorrection, contraction, completions, corrections,
            contextScores, contextIdentity,
        ) = nativeQuery
        val normalizedInput = input.canonicalLookupKey()
        // Candidates come back in dictionary case; the user's capitals must survive (#224).
        val locale = live?.language?.let { Locale.forLanguageTag(it.code) } ?: Locale.ROOT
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
            val typedCase = TypedCase.applyTo(word, input, locale)
            (CuratedNames.decision(typedCase) as? CuratedNames.Decision.Recase)?.casing ?: typedCase
        }
        val rankingCandidates = corrections.map {
            val key = it.word.canonicalLookupKey()
            CorrectionCandidate(key, it.cost.toDouble(), it.frequency, contextScores[key]?.coerceAtLeast(0) ?: 0)
        }
        val trieDecision = CorrectionRanking.decide(rankingCandidates)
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
        // #433: a word of the pair's other language stays as typed. Only a correction Space would
        // write is checked: with no fix, iOS's check asks the partner engine, which comes later.
        val keptForPartner = live != null && textBeforeCursor != null && offered == null &&
            (!isKnownWord || replacesKnownInput) && primaryCorrection != null &&
            keepsForPartner(live, input, textBeforeCursor, primaryCorrection)
        val englishLive = englishRules?.takeIf { live?.language == SupportedLanguage.ENGLISH && !keptForPartner }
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
        if (english == null && systemVerdict == null && nativeCandidates.isEmpty() && learned.isEmpty()) {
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
        )
    }

    /**
     * Whether the bilingual check (iOS `BilingualCheck`, #433) keeps [input] rather than letting
     * Space write [fix]: a word of the other language the keyboard language would correct. False
     * when the check is off or the activation changed since [live] was read.
     */
    private fun keepsForPartner(live: Activation, input: String, before: String, fix: String): Boolean {
        val partner = live.partner ?: return false
        val current = synchronized(lock) {
            (!closed && _activation.value === live).also { if (it) inFlightQueries++ }
        }
        if (!current) return false
        return try {
            BilingualCheck.decide(
                input, before, partner.active, partner.other,
                own = { CorrectionProposal.Autocorrect(fix, emptyList()) },
                theirs = { null },
            ).rule.keeps
        } finally {
            releaseQuery()
        }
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
            val seen = mutableSetOf<String>()
            val result = mutableListOf<String>()
            if (words.size == 2) {
                live.handle.predictAfterWords(words[0], words[1], limit).forEach { word ->
                    if (seen.add(word.canonicalLookupKey())) result += word
                }
            }
            if (result.size < limit) {
                live.handle.predictAfterWord(words.last(), limit).forEach { word ->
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
