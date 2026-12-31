package com.akane.kala.data.storage

import com.akane.kala.data.model.CapsuleAttachment
import com.akane.kala.data.security.VaultCipher
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream

/**
 * Stores encrypted copies of media files inside private internal storage.
 * Deleting original files from the device gallery never affects stored capsules.
 */
class IsolatedMediaStore(
    private val vaultRootDir: File,
    private val previewCacheRootDir: File
) {
    init {
        ensureVaultInitialized()
    }

    fun ensureVaultInitialized() {
        if (!vaultRootDir.exists()) {
            vaultRootDir.mkdirs()
        }
        val noMedia = File(vaultRootDir, ".nomedia")
        if (!noMedia.exists()) {
            noMedia.createNewFile()
        }
    }

    fun capsuleDir(capsuleId: String): File {
        val dir = File(vaultRootDir, "capsules/$capsuleId")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    fun importEncrypted(
        capsuleId: String,
        attachmentId: String,
        sourceStream: InputStream,
        cipher: VaultCipher
    ): Pair<String, Long> {
        ensureVaultInitialized()
        val storedFileName = "$attachmentId.kala"
        val dir = capsuleDir(capsuleId)
        val tmpFile = File(dir, "$storedFileName.tmp")
        val targetFile = File(dir, storedFileName)

        try {
            val plainSize = sourceStream.use { input ->
                FileOutputStream(tmpFile).buffered().use { output ->
                    cipher.encryptStream(input, output, "$capsuleId:$attachmentId")
                }
            }
            if (targetFile.exists()) targetFile.delete()
            check(tmpFile.renameTo(targetFile)) { "Gagal memindahkan berkas media ke brankas." }
            return storedFileName to plainSize
        } catch (t: Throwable) {
            if (tmpFile.exists()) tmpFile.delete()
            throw t
        }
    }

    fun encryptedFileFor(capsuleId: String, storedFileName: String): File {
        return File(File(vaultRootDir, "capsules/$capsuleId"), storedFileName)
    }

    fun decryptForPlayback(
        attachment: CapsuleAttachment,
        cipher: VaultCipher
    ): File {
        val encryptedFile = encryptedFileFor(attachment.capsuleId, attachment.storedFileName)
        check(encryptedFile.exists()) { "Berkas media kapsul tidak ditemukan di penyimpanan lokal." }

        val previewDir = File(previewCacheRootDir, "unlocked/${attachment.capsuleId}")
        if (!previewDir.exists()) previewDir.mkdirs()

        val ext = extractExtension(attachment.originalName, attachment.type.defaultExt)
        val outFile = File(previewDir, "${attachment.id}.$ext")
        if (outFile.exists() && outFile.length() == attachment.sizeBytes && attachment.sizeBytes > 0L) {
            return outFile
        }

        val tmpFile = File(previewDir, "${attachment.id}.$ext.tmp")
        try {
            FileInputStream(encryptedFile).buffered().use { input ->
                FileOutputStream(tmpFile).buffered().use { output ->
                    cipher.decryptStream(input, output, "${attachment.capsuleId}:${attachment.id}")
                }
            }
            if (outFile.exists()) outFile.delete()
            check(tmpFile.renameTo(outFile)) { "Gagal menyiapkan media untuk diputar." }
            return outFile
        } catch (t: Throwable) {
            if (tmpFile.exists()) tmpFile.delete()
            throw t
        }
    }

    fun deleteCapsuleFiles(capsuleId: String) {
        val vaultDir = File(vaultRootDir, "capsules/$capsuleId")
        if (vaultDir.exists()) {
            vaultDir.deleteRecursively()
        }
        val previewDir = File(previewCacheRootDir, "unlocked/$capsuleId")
        if (previewDir.exists()) {
            previewDir.deleteRecursively()
        }
    }

    fun clearAllUnlockedPreviews() {
        val unlockedDir = File(previewCacheRootDir, "unlocked")
        if (unlockedDir.exists()) {
            unlockedDir.deleteRecursively()
        }
    }

    private fun extractExtension(name: String, fallback: String): String {
        val raw = name.substringAfterLast('.', "").lowercase().filter { it.isLetterOrDigit() }
        return if (raw.length in 1..6) raw else fallback
    }
}
