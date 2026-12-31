package com.akane.kala.data.repository

import com.akane.kala.data.model.CapsuleAttachment
import com.akane.kala.data.model.CapsuleContent
import com.akane.kala.data.model.CapsuleHeader
import com.akane.kala.data.model.CapsuleLockedException
import com.akane.kala.data.model.LockStatus
import com.akane.kala.data.model.MediaType
import com.akane.kala.data.model.PendingAttachmentInput
import com.akane.kala.data.model.StoredCapsuleRecord
import com.akane.kala.data.security.VaultCipher
import com.akane.kala.data.storage.CapsuleStore
import com.akane.kala.data.storage.IsolatedMediaStore
import com.akane.kala.data.time.TimeLockPolicy
import com.akane.kala.data.time.TimeProvider
import java.io.File
import java.util.UUID

/**
 * Single source of truth enforcing immutability, strict time-locking,
 * local AES-256-GCM encryption, and isolated media copying.
 *
 * Notice by design: there is NO edit/update API for sealed capsules.
 */
class CapsuleRepository(
    private val store: CapsuleStore,
    private val mediaStore: IsolatedMediaStore,
    private val cipher: VaultCipher,
    private val timeProvider: TimeProvider
) {

    fun syncClockWatermark() {
        val nowWall = timeProvider.currentWallMs()
        if (nowWall > store.getMaxSeenWallMs()) {
            store.updateMaxSeenWallMs(nowWall)
        }
    }

    fun sealCapsule(
        title: String,
        messageText: String,
        unlockAtWallMs: Long,
        isSurprise: Boolean,
        attachments: List<PendingAttachmentInput>
    ): CapsuleHeader {
        val trimmedMessage = messageText.trim()
        require(trimmedMessage.isNotEmpty() || attachments.isNotEmpty()) {
            "Tulis pesan atau lampirkan minimal satu media sebelum menyegel."
        }

        val nowWall = timeProvider.currentWallMs()
        val nowElapsed = timeProvider.elapsedRealtimeMs()
        require(unlockAtWallMs >= nowWall + TimeLockPolicy.MIN_FUTURE_LEAD_MS) {
            "Waktu buka harus minimal 30 detik di masa depan."
        }

        syncClockWatermark()

        val capsuleId = UUID.randomUUID().toString()
        val storedAttachments = mutableListOf<CapsuleAttachment>()

        try {
            for (input in attachments) {
                val attachmentId = UUID.randomUUID().toString()
                val (storedName, sizeBytes) = mediaStore.importEncrypted(
                    capsuleId = capsuleId,
                    attachmentId = attachmentId,
                    sourceStream = input.openStream(),
                    cipher = cipher
                )
                storedAttachments.add(
                    CapsuleAttachment(
                        id = attachmentId,
                        capsuleId = capsuleId,
                        type = input.type,
                        originalName = input.originalName.ifBlank { "media.${input.type.defaultExt}" },
                        mimeType = input.mimeType.ifBlank { "application/octet-stream" },
                        sizeBytes = sizeBytes,
                        storedFileName = storedName,
                        createdAtWallMs = nowWall
                    )
                )
            }

            val encryptedMessage = cipher.encryptString(trimmedMessage, "$capsuleId:message")
            val header = CapsuleHeader(
                id = capsuleId,
                title = title.trim().ifBlank { "Untuk diriku nanti" },
                sealedAtWallMs = nowWall,
                sealedAtElapsedMs = nowElapsed,
                unlockAtWallMs = unlockAtWallMs,
                requiredDurationMs = (unlockAtWallMs - nowWall).coerceAtLeast(0L),
                isSurprise = isSurprise,
                delivered = false,
                openedAtWallMs = 0L,
                photoCount = storedAttachments.count { it.type == MediaType.PHOTO },
                videoCount = storedAttachments.count { it.type == MediaType.VIDEO },
                audioCount = storedAttachments.count { it.type == MediaType.AUDIO }
            )

            store.insertCapsule(
                StoredCapsuleRecord(
                    header = header,
                    encryptedMessageBase64 = encryptedMessage,
                    attachments = storedAttachments
                )
            )
            return header
        } catch (t: Throwable) {
            mediaStore.deleteCapsuleFiles(capsuleId)
            throw t
        }
    }

    fun listHeaders(): List<CapsuleHeader> {
        syncClockWatermark()
        return store.getAllHeaders()
    }

    fun getHeader(capsuleId: String): CapsuleHeader? {
        return store.getRecord(capsuleId)?.header
    }

    fun getLockStatus(header: CapsuleHeader): LockStatus {
        val nowWall = timeProvider.currentWallMs()
        val nowElapsed = timeProvider.elapsedRealtimeMs()
        val maxSeen = store.getMaxSeenWallMs()
        if (nowWall > maxSeen) {
            store.updateMaxSeenWallMs(nowWall)
        }
        return TimeLockPolicy.evaluate(
            header = header,
            nowWallMs = nowWall,
            nowElapsedMs = nowElapsed,
            maxSeenWallMs = maxSeen
        )
    }

    fun markDelivered(capsuleId: String) {
        store.markDelivered(capsuleId)
    }

    /**
     * Strictly refuses to decrypt or return content while locked.
     */
    fun openCapsule(capsuleId: String): CapsuleContent {
        val record = store.getRecord(capsuleId)
            ?: throw NoSuchElementException("Kapsul tidak ditemukan.")

        val status = getLockStatus(record.header)
        if (status is LockStatus.Locked) {
            throw CapsuleLockedException(
                message = status.tamperReason ?: "Kapsul masih tersegel dan belum boleh dibuka.",
                remainingMs = status.remainingMs,
                isClockTampered = status.isClockTampered
            )
        }

        val nowWall = timeProvider.currentWallMs()
        val finalHeader = if (!record.header.isOpened) {
            store.markOpened(capsuleId, nowWall)
            record.header.copy(openedAtWallMs = nowWall, delivered = true)
        } else {
            record.header
        }

        val plaintext = cipher.decryptString(record.encryptedMessageBase64, "$capsuleId:message")
        return CapsuleContent(
            header = finalHeader,
            messageText = plaintext,
            attachments = record.attachments
        )
    }

    /**
     * Strictly refuses to decrypt any media file while capsule is locked.
     */
    fun resolveUnlockedMediaFile(capsuleId: String, attachmentId: String): File {
        val record = store.getRecord(capsuleId)
            ?: throw NoSuchElementException("Kapsul tidak ditemukan.")

        val status = getLockStatus(record.header)
        if (status is LockStatus.Locked) {
            throw CapsuleLockedException(
                message = status.tamperReason ?: "Media tersegel tidak dapat diakses sebelum waktunya.",
                remainingMs = status.remainingMs,
                isClockTampered = status.isClockTampered
            )
        }

        val attachment = record.attachments.firstOrNull { it.id == attachmentId }
            ?: throw NoSuchElementException("Lampiran tidak ditemukan.")
        return mediaStore.decryptForPlayback(attachment, cipher)
    }

    /**
     * Strictly refuses to delete/burn any capsule before its unlock time.
     */
    fun burnCapsule(capsuleId: String) {
        val record = store.getRecord(capsuleId)
            ?: throw NoSuchElementException("Kapsul tidak ditemukan.")

        val status = getLockStatus(record.header)
        if (status is LockStatus.Locked) {
            throw CapsuleLockedException(
                message = "Kapsul yang masih tersegel tidak dapat dihapus sebelum tanggal bukanya tiba.",
                remainingMs = status.remainingMs,
                isClockTampered = status.isClockTampered
            )
        }

        mediaStore.deleteCapsuleFiles(capsuleId)
        store.deleteCapsule(capsuleId)
    }

    fun clearTemporaryPreviews() {
        mediaStore.clearAllUnlockedPreviews()
    }
}
