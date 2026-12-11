package dev.pivisolutions.dictus.history

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * Version 1 to 2 (#429): a history saved before the source column opens with every row intact,
 * read as a dictation never opened. The version 1 file is written with the SQL of
 * `schemas/.../1.json`, as the previous release left it on the phone.
 */
@RunWith(RobolectricTestRunner::class)
class TranscriptionHistoryMigrationTest {

    private lateinit var context: Context
    private val name = "migration-test.db"

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(name)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    private fun writeVersion1(vararg texts: String) {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name).apply { parentFile?.mkdirs() }, null).use { db ->
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `transcription_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`text` TEXT NOT NULL, `requestedLanguage` TEXT NOT NULL, `durationMillis` INTEGER NOT NULL, " +
                    "`modelKey` TEXT NOT NULL, `provider` TEXT NOT NULL, `createdAtEpochMillis` INTEGER NOT NULL)",
            )
            db.execSQL("CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
            db.execSQL("INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'c570d8de47a87101fedd1ddb7bbf16a9')")
            texts.forEachIndexed { index, text ->
                db.execSQL(
                    "INSERT INTO transcription_history (text, requestedLanguage, durationMillis, modelKey, provider, createdAtEpochMillis) " +
                        "VALUES (?, 'fr', ?, 'small-q5_1', 'WHISPER', ?)",
                    arrayOf<Any>(text, 1_000L * (index + 1), 100L * (index + 1)),
                )
            }
            db.version = 1
        }
    }

    private fun openMigrated(): TranscriptionHistoryDatabase =
        Room.databaseBuilder(context, TranscriptionHistoryDatabase::class.java, name)
            .addMigrations(TranscriptionHistoryDatabase.MIGRATION_1_2)
            .allowMainThreadQueries()
            .build()

    @Test
    fun `rows saved before the migration are dictations, unread, with every field kept`() = runBlocking {
        writeVersion1("première dictée", "deuxième dictée")

        val database = openMigrated()
        try {
            val rows = database.transcriptionHistoryDao().getAll()

            assertEquals(listOf("deuxième dictée", "première dictée"), rows.map { it.text })
            assertEquals(listOf(TranscriptionSource.DICTATION, TranscriptionSource.DICTATION), rows.map { it.source })
            rows.forEach {
                assertNull(it.openedAtEpochMillis)
                assertNull(it.voiceNoteId)
            }
            assertEquals(listOf(2_000L, 1_000L), rows.map { it.durationMillis })
            assertEquals(listOf(200L, 100L), rows.map { it.createdAtEpochMillis })
            assertEquals(setOf("fr"), rows.map { it.requestedLanguage }.toSet())
        } finally {
            database.close()
        }
    }

    @Test
    fun `a migrated history takes a shared voice note and keeps its first read mark`() = runBlocking {
        writeVersion1("dictée")

        val database = openMigrated()
        try {
            val dao = database.transcriptionHistoryDao()
            val id = dao.insert(
                TranscriptionHistoryEntry(
                    text = "message vocal",
                    requestedLanguage = "fr",
                    durationMillis = 5_000,
                    modelKey = "small-q5_1",
                    provider = "WHISPER",
                    createdAtEpochMillis = 300,
                    source = TranscriptionSource.SHARED_FILE,
                ),
            )
            assertEquals(1, dao.markOpened(id, atMillis = 400))
            assertEquals(0, dao.markOpened(id, atMillis = 500))

            val note = dao.getAll().first { it.id == id }
            assertEquals(TranscriptionSource.SHARED_FILE, note.source)
            assertEquals(400L, note.openedAtEpochMillis)
        } finally {
            database.close()
        }
    }
}
