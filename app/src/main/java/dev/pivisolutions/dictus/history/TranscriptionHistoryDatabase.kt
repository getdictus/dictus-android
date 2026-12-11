package dev.pivisolutions.dictus.history

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [TranscriptionHistoryEntry::class],
    version = 2,
    exportSchema = true,
)
abstract class TranscriptionHistoryDatabase : RoomDatabase() {
    abstract fun transcriptionHistoryDao(): TranscriptionHistoryDao

    companion object {
        const val NAME = "transcription-history.db"

        /**
         * Version 2 (#429): where the text came from, when a voice note was read, and which queue
         * note it was. Columns are
         * only added: every saved row keeps its text and reads as a dictation, never read.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `transcription_history` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'DICTATION'")
                db.execSQL("ALTER TABLE `transcription_history` ADD COLUMN `openedAtEpochMillis` INTEGER")
                db.execSQL("ALTER TABLE `transcription_history` ADD COLUMN `voiceNoteId` TEXT")
            }
        }
    }
}
