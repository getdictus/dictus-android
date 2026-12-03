package dev.pivisolutions.dictus.ime.suggestion

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.textservice.SentenceSuggestionsInfo
import android.view.textservice.SpellCheckerSession
import android.view.textservice.SuggestionsInfo
import android.view.textservice.TextInfo
import android.view.textservice.TextServicesManager
import java.util.Locale
import timber.log.Timber

/**
 * The system spell checker the user picked (Gboard's, another one, or none), asked in US English,
 * as iOS asks `UITextChecker` in en_US (#456, dictus-ios `AppleDictionaryAutocorrect.swift:63-80`).
 *
 * The session is opened on the main thread at the first request, so a keyboard whose switch is off
 * never opens one. No spell checker, spell checking turned off in the system settings, or a
 * session the system refuses: every request answers null, and the keyboard is develop's.
 *
 * A word is in the dictionary when the spell checker says so (`RESULT_ATTR_IN_THE_DICTIONARY`) and
 * does not call it a typo. A spell checker that never sets the flag keeps no word: the trie decides,
 * as on develop.
 *
 * WHY sentence suggestions: they are what TextView's own spell checking asks, so every spell checker
 * answers them; the word-level call is deprecated since API 16. Each word is a sentence of its own.
 * Each request carries its own cookie, which the spell checker hands back on each word's answer; an
 * answer without one is matched to the oldest request, as a session answers in order.
 */
class AndroidSystemSpellChecker(
    private val context: Context,
    private val mainHandler: Handler = Handler(Looper.getMainLooper()),
) : SystemSpellChecker, SpellCheckerSession.SpellCheckerSessionListener {
    private class Request(val cookie: Int, val size: Int, val answer: (List<Boolean>?) -> Unit)

    // Main thread only.
    private var session: SpellCheckerSession? = null
    private var refused = false
    private var closed = false
    private val waiting = ArrayDeque<Request>()
    private var nextCookie = 0

    override fun ask(words: List<String>, answer: (List<Boolean>?) -> Unit) {
        mainHandler.post {
            if (closed) return@post
            // A spell checker changed or stopped in the settings disconnects the session: its
            // pending requests will not be answered, so they are dropped and a new one is opened.
            if (session?.isSessionDisconnected == true) {
                session?.close()
                session = null
                waiting.clear()
            }
            val live = session ?: open()
            if (live == null) {
                answer(null)
                return@post
            }
            val cookie = ++nextCookie
            waiting.addLast(Request(cookie, words.size, answer))
            live.getSentenceSuggestions(
                words.mapIndexed { index, word -> TextInfo(word, 0, word.length, cookie, index) }.toTypedArray(),
                SUGGESTIONS_LIMIT,
            )
        }
    }

    private fun open(): SpellCheckerSession? {
        if (refused) return null
        val manager = context.getSystemService(TextServicesManager::class.java)
        val enabled = manager != null &&
            (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.isSpellCheckerEnabled)
        session = if (enabled) {
            runCatching { manager?.newSpellCheckerSession(null, Locale.US, this, false) }
                .onFailure { Timber.w(it, "System spell checker: session failed") }
                .getOrNull()
        } else {
            null
        }
        refused = session == null
        Timber.i(
            "System spell checker: %s",
            session?.spellChecker?.packageName?.let { "session opened ($it)" } ?: "none",
        )
        return session
    }

    override fun onGetSentenceSuggestions(results: Array<out SentenceSuggestionsInfo?>?) {
        val cookie = results?.firstNotNullOfOrNull { sentence ->
            sentence?.takeIf { it.suggestionsCount > 0 }?.getSuggestionsInfoAt(0)?.cookie
        }
        // Requests older than the one answered were dropped by the spell checker: the cache asks
        // their words again after its timeout.
        val request = when {
            cookie == null -> waiting.removeFirstOrNull() ?: return
            // The answer to a request dropped with its session.
            waiting.none { it.cookie == cookie } -> return
            else -> {
                while (waiting.first().cookie != cookie) waiting.removeFirst()
                waiting.removeFirst()
            }
        }
        val known = BooleanArray(request.size)
        results?.forEachIndexed { index, sentence ->
            if (index < known.size && sentence != null) known[index] = holdsWord(sentence)
        }
        request.answer(known.toList())
    }

    // Word-level answers: only sentence suggestions are asked.
    override fun onGetSuggestions(results: Array<out SuggestionsInfo>?) = Unit

    override fun close() {
        mainHandler.post {
            closed = true
            session?.close()
            session = null
            waiting.clear()
        }
    }

    private companion object {
        /** The answer needs only the attributes; one suggestion keeps the spell checker's work small. */
        const val SUGGESTIONS_LIMIT = 1

        /** The one-word sentence holds its word: in the dictionary, and not a typo. */
        fun holdsWord(sentence: SentenceSuggestionsInfo): Boolean {
            if (sentence.suggestionsCount == 0) return false
            return (0 until sentence.suggestionsCount).all { index ->
                val attributes = sentence.getSuggestionsInfoAt(index)?.suggestionsAttributes ?: 0
                attributes and SuggestionsInfo.RESULT_ATTR_IN_THE_DICTIONARY != 0 &&
                    attributes and SuggestionsInfo.RESULT_ATTR_LOOKS_LIKE_TYPO == 0
            }
        }
    }
}
