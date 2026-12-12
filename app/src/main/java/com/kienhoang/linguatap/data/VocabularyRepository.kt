package com.kienhoang.linguatap.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The on-device vocabulary book. Each row keeps the saved card as JSON, so the book opens with
 * the same meanings and examples the learner saw, even offline.
 */
internal class VocabularyRepository(
    context: Context,
    databaseName: String = "vocabulary.db",
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val database =
        object : SQLiteOpenHelper(context.applicationContext, databaseName, null, DATABASE_VERSION) {
            override fun onCreate(db: SQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE entries (" +
                        "id TEXT PRIMARY KEY, " +
                        "payload TEXT NOT NULL, " +
                        "saved_at INTEGER NOT NULL)",
                )
            }

            override fun onUpgrade(
                db: SQLiteDatabase,
                oldVersion: Int,
                newVersion: Int,
            ) = Unit
        }
    private val mutex = Mutex()
    private val _entries = MutableStateFlow<List<SavedEntry>>(emptyList())
    val entries = _entries.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) { mutex.withLock { publish() } }

    suspend fun save(entry: SavedEntry): SavedEntry =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val existingSavedAt = savedAtOf(entry.id)
                val saved =
                    entry.copy(
                        savedAt = existingSavedAt ?: entry.savedAt.takeIf { it > 0L } ?: now(),
                    )
                database.writableDatabase.insertWithOnConflict(
                    "entries",
                    null,
                    ContentValues().apply {
                        put("id", saved.id)
                        put("payload", saved.toJson().toString())
                        put("saved_at", saved.savedAt)
                    },
                    SQLiteDatabase.CONFLICT_REPLACE,
                )
                publish()
                saved
            }
        }

    suspend fun delete(id: String) =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                database.writableDatabase.delete("entries", "id = ?", arrayOf(id))
                publish()
            }
        }

    suspend fun contains(id: String): Boolean =
        withContext(Dispatchers.IO) {
            mutex.withLock { savedAtOf(id) != null }
        }

    private fun savedAtOf(id: String): Long? =
        database.readableDatabase.query(
            "entries",
            arrayOf("saved_at"),
            "id = ?",
            arrayOf(id),
            null,
            null,
            null,
        ).use { cursor ->
            if (cursor.moveToNext()) cursor.getLong(0) else null
        }

    private fun publish() {
        val list = mutableListOf<SavedEntry>()
        database.readableDatabase.query(
            "entries",
            arrayOf("payload"),
            null,
            null,
            null,
            null,
            "saved_at DESC, rowid DESC",
        ).use { cursor ->
            while (cursor.moveToNext()) {
                savedEntryFromJson(cursor.getString(0))?.let(list::add)
            }
        }
        _entries.value = list
    }

    fun close() = database.close()

    private companion object {
        const val DATABASE_VERSION = 1
    }
}
