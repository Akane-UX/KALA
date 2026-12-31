package com.akane.kala.data.storage

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.akane.kala.data.model.CapsuleAttachment
import com.akane.kala.data.model.CapsuleHeader
import com.akane.kala.data.model.MediaType
import com.akane.kala.data.model.StoredCapsuleRecord

class SqliteCapsuleStore(context: Context) :
    SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION),
    CapsuleStore {

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE capsules (
                id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                encrypted_message TEXT NOT NULL,
                sealed_at_wall_ms INTEGER NOT NULL,
                sealed_at_elapsed_ms INTEGER NOT NULL,
                unlock_at_wall_ms INTEGER NOT NULL,
                required_duration_ms INTEGER NOT NULL,
                is_surprise INTEGER NOT NULL,
                delivered INTEGER NOT NULL DEFAULT 0,
                opened_at_wall_ms INTEGER NOT NULL DEFAULT 0,
                photo_count INTEGER NOT NULL DEFAULT 0,
                video_count INTEGER NOT NULL DEFAULT 0,
                audio_count INTEGER NOT NULL DEFAULT 0
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE attachments (
                id TEXT PRIMARY KEY,
                capsule_id TEXT NOT NULL,
                media_type TEXT NOT NULL,
                original_name TEXT NOT NULL,
                mime_type TEXT NOT NULL,
                size_bytes INTEGER NOT NULL,
                stored_file_name TEXT NOT NULL,
                created_at_wall_ms INTEGER NOT NULL,
                FOREIGN KEY(capsule_id) REFERENCES capsules(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )

        db.execSQL(
            """
            CREATE TABLE vault_meta (
                key TEXT PRIMARY KEY,
                value_long INTEGER NOT NULL
            )
            """.trimIndent()
        )

        db.execSQL("CREATE INDEX idx_capsules_unlock ON capsules(unlock_at_wall_ms)")
        db.execSQL("CREATE INDEX idx_attachments_capsule ON attachments(capsule_id)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // v1 initial schema
    }

    override fun insertCapsule(record: StoredCapsuleRecord) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val h = record.header
            val cv = ContentValues().apply {
                put("id", h.id)
                put("title", h.title)
                put("encrypted_message", record.encryptedMessageBase64)
                put("sealed_at_wall_ms", h.sealedAtWallMs)
                put("sealed_at_elapsed_ms", h.sealedAtElapsedMs)
                put("unlock_at_wall_ms", h.unlockAtWallMs)
                put("required_duration_ms", h.requiredDurationMs)
                put("is_surprise", if (h.isSurprise) 1 else 0)
                put("delivered", if (h.delivered) 1 else 0)
                put("opened_at_wall_ms", h.openedAtWallMs)
                put("photo_count", h.photoCount)
                put("video_count", h.videoCount)
                put("audio_count", h.audioCount)
            }
            db.insertOrThrow("capsules", null, cv)

            for (att in record.attachments) {
                val acv = ContentValues().apply {
                    put("id", att.id)
                    put("capsule_id", att.capsuleId)
                    put("media_type", att.type.name)
                    put("original_name", att.originalName)
                    put("mime_type", att.mimeType)
                    put("size_bytes", att.sizeBytes)
                    put("stored_file_name", att.storedFileName)
                    put("created_at_wall_ms", att.createdAtWallMs)
                }
                db.insertOrThrow("attachments", null, acv)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    override fun getAllHeaders(): List<CapsuleHeader> {
        val db = readableDatabase
        val result = mutableListOf<CapsuleHeader>()
        db.rawQuery(
            """
            SELECT id, title, sealed_at_wall_ms, sealed_at_elapsed_ms, unlock_at_wall_ms,
                   required_duration_ms, is_surprise, delivered, opened_at_wall_ms,
                   photo_count, video_count, audio_count
            FROM capsules
            ORDER BY unlock_at_wall_ms ASC
            """.trimIndent(),
            null
        ).use { c ->
            while (c.moveToNext()) {
                result.add(readHeader(c))
            }
        }
        return result
    }

    override fun getRecord(capsuleId: String): StoredCapsuleRecord? {
        val db = readableDatabase
        var header: CapsuleHeader? = null
        var encryptedMessage = ""

        db.rawQuery(
            """
            SELECT id, title, sealed_at_wall_ms, sealed_at_elapsed_ms, unlock_at_wall_ms,
                   required_duration_ms, is_surprise, delivered, opened_at_wall_ms,
                   photo_count, video_count, audio_count, encrypted_message
            FROM capsules
            WHERE id = ?
            """.trimIndent(),
            arrayOf(capsuleId)
        ).use { c ->
            if (c.moveToFirst()) {
                header = readHeader(c)
                encryptedMessage = c.getString(12)
            }
        }

        val foundHeader = header ?: return null
        val attachments = mutableListOf<CapsuleAttachment>()
        db.rawQuery(
            """
            SELECT id, capsule_id, media_type, original_name, mime_type,
                   size_bytes, stored_file_name, created_at_wall_ms
            FROM attachments
            WHERE capsule_id = ?
            ORDER BY created_at_wall_ms ASC
            """.trimIndent(),
            arrayOf(capsuleId)
        ).use { c ->
            while (c.moveToNext()) {
                attachments.add(
                    CapsuleAttachment(
                        id = c.getString(0),
                        capsuleId = c.getString(1),
                        type = MediaType.valueOf(c.getString(2)),
                        originalName = c.getString(3),
                        mimeType = c.getString(4),
                        sizeBytes = c.getLong(5),
                        storedFileName = c.getString(6),
                        createdAtWallMs = c.getLong(7)
                    )
                )
            }
        }

        return StoredCapsuleRecord(
            header = foundHeader,
            encryptedMessageBase64 = encryptedMessage,
            attachments = attachments
        )
    }

    override fun markDelivered(capsuleId: String) {
        val cv = ContentValues().apply { put("delivered", 1) }
        writableDatabase.update("capsules", cv, "id = ?", arrayOf(capsuleId))
    }

    override fun markOpened(capsuleId: String, openedAtWallMs: Long) {
        val cv = ContentValues().apply {
            put("opened_at_wall_ms", openedAtWallMs)
            put("delivered", 1)
        }
        writableDatabase.update("capsules", cv, "id = ? AND opened_at_wall_ms = 0", arrayOf(capsuleId))
    }

    override fun deleteCapsule(capsuleId: String) {
        writableDatabase.delete("capsules", "id = ?", arrayOf(capsuleId))
    }

    override fun getMaxSeenWallMs(): Long {
        readableDatabase.rawQuery(
            "SELECT value_long FROM vault_meta WHERE key = ?",
            arrayOf(KEY_MAX_SEEN_WALL)
        ).use { c ->
            return if (c.moveToFirst()) c.getLong(0) else 0L
        }
    }

    override fun updateMaxSeenWallMs(wallMs: Long) {
        val current = getMaxSeenWallMs()
        if (wallMs > current) {
            val cv = ContentValues().apply {
                put("key", KEY_MAX_SEEN_WALL)
                put("value_long", wallMs)
            }
            writableDatabase.insertWithOnConflict("vault_meta", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    private fun readHeader(c: Cursor): CapsuleHeader {
        return CapsuleHeader(
            id = c.getString(0),
            title = c.getString(1),
            sealedAtWallMs = c.getLong(2),
            sealedAtElapsedMs = c.getLong(3),
            unlockAtWallMs = c.getLong(4),
            requiredDurationMs = c.getLong(5),
            isSurprise = c.getInt(6) == 1,
            delivered = c.getInt(7) == 1,
            openedAtWallMs = c.getLong(8),
            photoCount = c.getInt(9),
            videoCount = c.getInt(10),
            audioCount = c.getInt(11)
        )
    }

    companion object {
        private const val DB_NAME = "kala_vault.db"
        private const val DB_VERSION = 1
        private const val KEY_MAX_SEEN_WALL = "max_seen_wall_ms"
    }
}
