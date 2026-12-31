package com.akane.kala.data.model

import java.io.InputStream

enum class MediaType(val label: String, val defaultExt: String) {
    PHOTO("Foto", "jpg"),
    VIDEO("Video", "mp4"),
    AUDIO("Musik", "mp3")
}

enum class SchedulePreset(val label: String) {
    TOMORROW("Besok"),
    ONE_WEEK("1 Minggu"),
    ONE_MONTH("1 Bulan"),
    SIX_MONTHS("6 Bulan"),
    ONE_YEAR("1 Tahun"),
    SURPRISE("Kejutan"),
    CUSTOM("Pilih Tanggal")
}

data class CapsuleAttachment(
    val id: String,
    val capsuleId: String,
    val type: MediaType,
    val originalName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val storedFileName: String,
    val createdAtWallMs: Long
)

data class PendingAttachmentInput(
    val type: MediaType,
    val originalName: String,
    val mimeType: String,
    val openStream: () -> InputStream
)

/**
 * Safe metadata exposed for sealed and opened capsules.
 * Never carries decrypted message text or media payloads.
 */
data class CapsuleHeader(
    val id: String,
    val title: String,
    val sealedAtWallMs: Long,
    val sealedAtElapsedMs: Long,
    val unlockAtWallMs: Long,
    val requiredDurationMs: Long,
    val isSurprise: Boolean,
    val delivered: Boolean,
    val openedAtWallMs: Long,
    val photoCount: Int,
    val videoCount: Int,
    val audioCount: Int
) {
    val totalAttachments: Int
        get() = photoCount + videoCount + audioCount

    val isOpened: Boolean
        get() = openedAtWallMs > 0L
}

/**
 * Decrypted capsule payload. Returned only when TimeLockPolicy permits unlocking.
 */
data class CapsuleContent(
    val header: CapsuleHeader,
    val messageText: String,
    val attachments: List<CapsuleAttachment>
)

sealed class LockStatus {
    data class Locked(
        val remainingMs: Long,
        val isClockTampered: Boolean = false,
        val tamperReason: String? = null
    ) : LockStatus()

    data object ReadyToOpen : LockStatus()

    data class Opened(val openedAtWallMs: Long) : LockStatus()
}

data class StoredCapsuleRecord(
    val header: CapsuleHeader,
    val encryptedMessageBase64: String,
    val attachments: List<CapsuleAttachment>
)

class CapsuleLockedException(
    message: String,
    val remainingMs: Long = 0L,
    val isClockTampered: Boolean = false
) : IllegalStateException(message)
