package dev.pivisolutions.dictus.history

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Where a saved text came from, iOS `TranscriptionSource` (#429). Every row written before the
 * column existed is a dictation: the migration gives them [DICTATION].
 */
enum class TranscriptionSource {
    DICTATION,

    /** A voice note shared to Dictus and transcribed (#419). */
    SHARED_FILE,
}

/** Durable, app-private metadata for one successful transcription. */
@Entity(tableName = "transcription_history")
data class TranscriptionHistoryEntry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val text: String,
    val requestedLanguage: String,
    val durationMillis: Long,
    val modelKey: String,
    val provider: String,
    val createdAtEpochMillis: Long,
    @ColumnInfo(defaultValue = "DICTATION") val source: TranscriptionSource = TranscriptionSource.DICTATION,
    /**
     * When a voice note's transcript was first seen, iOS `TranscriptionRecord.openedAt`. Null for a
     * voice note nobody has read yet, and for every dictation.
     */
    val openedAtEpochMillis: Long? = null,
    /**
     * The queue's id of the voice note this row came from, iOS `TranscriptionRecord.id` being the
     * note's: a note transcribed again after its queue write failed finds its row and adds none.
     * Null for every dictation.
     */
    val voiceNoteId: String? = null,
) {
    /** iOS `isUnreadVoiceNote`: a shared voice note nobody has opened, here or in the keyboard reader. */
    val isUnreadVoiceNote: Boolean get() = source == TranscriptionSource.SHARED_FILE && openedAtEpochMillis == null
}
