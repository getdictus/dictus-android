package dev.pivisolutions.dictus.core.voicenotes

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import timber.log.Timber
import java.io.File
import java.io.IOException

/**
 * The transcripts offered to the keyboard, on disk in `keyboard.json` beside the queue (#428), iOS
 * `VoiceNoteKeyboardDeliveryStore`.
 *
 * WHY a [StateFlow]: the keyboard runs in the app's process, so it collects [state] and sees a note
 * the moment it is published, with no polling and no broadcast. WHY on disk as well: the process
 * can die between the share and the next keyboard opening, and the note must still be there.
 *
 * Expired notes are filtered on read ([KeyboardVoiceNotes.pending]), so one is never shown even if
 * nothing withdrew it; [withdrawExpired] only keeps the file small.
 *
 * Every method is synchronised: the processor publishes while the keyboard records its uses.
 */
class KeyboardVoiceNoteStore(directory: File, private val now: () -> Long = System::currentTimeMillis) {

    private val file = File(directory, "keyboard.json")

    private val _state = MutableStateFlow(read(file))
    val state: StateFlow<KeyboardVoiceNotes> = _state.asStateFlow()

    init {
        withdrawExpired()
    }

    fun pending(): List<KeyboardVoiceNote> = _state.value.pending(now())

    fun publish(note: KeyboardVoiceNote) = mutate { it.publish(note) }

    fun withdraw(id: String) = mutate { it.withdraw(id) }

    /** « Effacer l'historique »: every text, with what was recorded about it (#598). */
    fun clear() = mutate { KeyboardVoiceNotes() }

    fun withdrawExpired() = mutate { it.withdrawExpired(now()) }

    fun noteUsed(id: String) = mutate { it.used(id, now()) }

    fun markPresented(ids: Collection<String>) = mutate { it.markPresented(ids) }

    fun acknowledge(id: String) = mutate { it.acknowledge(id, now()) }

    fun clearReceipt(id: String) = mutate { it.clearReceipt(id) }

    /** Applies [change] and publishes it once on disk; false when it could not be written. */
    @Synchronized
    fun mutate(change: (KeyboardVoiceNotes) -> KeyboardVoiceNotes): Boolean {
        val candidate = change(_state.value)
        if (candidate == _state.value) return true
        if (!write(candidate)) return false
        _state.value = candidate
        return true
    }

    private fun write(value: KeyboardVoiceNotes): Boolean = try {
        file.parentFile?.mkdirs()
        val temporary = File(file.parentFile, "${file.name}.tmp")
        temporary.writeText(encode(value))
        if (!temporary.renameTo(file)) throw IOException("rename failed")
        true
    } catch (e: IOException) {
        // Counts only: a transcript is someone else's words.
        Timber.w("Keyboard voice notes write failed: notes=%d, error=%s", value.notes.size, e.javaClass.simpleName)
        false
    }

    companion object {

        internal fun encode(value: KeyboardVoiceNotes): String = JSONObject()
            .put(
                "notes",
                JSONArray().apply {
                    value.notes.forEach { note ->
                        put(
                            JSONObject()
                                .put("id", note.id)
                                .put("transcript", note.transcript)
                                .put("sharedAt", note.sharedAt)
                                .put("transcribedAt", note.transcribedAt)
                                .put("language", note.language ?: JSONObject.NULL)
                                .put("durationSeconds", note.durationSeconds ?: JSONObject.NULL)
                                .put("inHistory", note.inHistory),
                        )
                    }
                },
            )
            .put("lastUsed", JSONObject(value.lastUsed as Map<*, *>))
            .put("presented", JSONArray(value.presented.toList()))
            .put("receipts", JSONObject(value.receipts as Map<*, *>))
            .toString()

        /** A file that will not decode offers nothing rather than crashing the keyboard. */
        internal fun decode(json: String): KeyboardVoiceNotes = try {
            val root = JSONObject(json)
            val notes = root.getJSONArray("notes")
            val presented = root.getJSONArray("presented")
            KeyboardVoiceNotes(
                lastUsed = root.getJSONObject("lastUsed").longs(),
                presented = (0 until presented.length()).mapTo(HashSet()) { presented.getString(it) },
                receipts = root.getJSONObject("receipts").longs(),
            ).let { decoded ->
                (0 until notes.length()).fold(decoded) { all, index ->
                    val item = notes.getJSONObject(index)
                    all.publish(
                        KeyboardVoiceNote(
                            id = item.getString("id"),
                            transcript = item.getString("transcript"),
                            sharedAt = item.getLong("sharedAt"),
                            transcribedAt = item.getLong("transcribedAt"),
                            language = if (item.isNull("language")) null else item.getString("language"),
                            durationSeconds = if (item.isNull("durationSeconds")) null else item.getInt("durationSeconds"),
                            inHistory = item.optBoolean("inHistory"),
                        ),
                    )
                }
            }
        } catch (e: JSONException) {
            KeyboardVoiceNotes()
        }

        private fun read(file: File): KeyboardVoiceNotes =
            if (file.exists()) decode(runCatching { file.readText() }.getOrDefault("")) else KeyboardVoiceNotes()

        private fun JSONObject.longs(): Map<String, Long> = keys().asSequence().associateWith { getLong(it) }
    }
}
