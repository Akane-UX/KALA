package com.akane.kala.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

interface VaultCipher {
    fun encryptString(plaintext: String, aad: String): String
    fun decryptString(encodedCiphertext: String, aad: String): String
    fun encryptStream(input: InputStream, output: OutputStream, aadPrefix: String): Long
    fun decryptStream(input: InputStream, output: OutputStream, aadPrefix: String): Long
}

abstract class BaseAesGcmVaultCipher : VaultCipher {
    protected abstract fun secretKey(): SecretKey

    override fun encryptString(plaintext: String, aad: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
        val combined = ByteBuffer.allocate(4 + iv.size + ciphertext.size)
            .putInt(iv.size)
            .put(iv)
            .put(ciphertext)
            .array()
        return Base64.getEncoder().encodeToString(combined)
    }

    override fun decryptString(encodedCiphertext: String, aad: String): String {
        val raw = Base64.getDecoder().decode(encodedCiphertext)
        val buffer = ByteBuffer.wrap(raw)
        val ivLen = buffer.int
        require(ivLen in 12..16) { "Invalid IV length: $ivLen" }
        val iv = ByteArray(ivLen)
        buffer.get(iv)
        val ciphertext = ByteArray(buffer.remaining())
        buffer.get(ciphertext)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(ciphertext), Charsets.UTF_8)
    }

    override fun encryptStream(input: InputStream, output: OutputStream, aadPrefix: String): Long {
        val dos = DataOutputStream(output)
        dos.write(STREAM_MAGIC)
        dos.writeInt(CHUNK_SIZE)

        val buffer = ByteArray(CHUNK_SIZE)
        var chunkIndex = 0L
        var totalPlainBytes = 0L

        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            totalPlainBytes += read

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey())
            cipher.updateAAD("$aadPrefix#$chunkIndex".toByteArray(Charsets.UTF_8))
            val iv = cipher.iv
            val encrypted = cipher.doFinal(buffer, 0, read)

            dos.writeInt(iv.size)
            dos.write(iv)
            dos.writeInt(encrypted.size)
            dos.write(encrypted)
            chunkIndex++
        }

        // Sentinel 0 marks clean end of stream
        dos.writeInt(0)
        dos.flush()
        return totalPlainBytes
    }

    override fun decryptStream(input: InputStream, output: OutputStream, aadPrefix: String): Long {
        val dis = DataInputStream(input)
        val magic = ByteArray(STREAM_MAGIC.size)
        dis.readFully(magic)
        require(magic.contentEquals(STREAM_MAGIC)) { "Invalid Kala encrypted media header" }

        val chunkSize = dis.readInt()
        require(chunkSize in 1024..(4 * 1024 * 1024)) { "Invalid chunk size: $chunkSize" }

        var chunkIndex = 0L
        var totalPlainBytes = 0L

        while (true) {
            val ivLen = dis.readInt()
            if (ivLen == 0) break
            require(ivLen in 12..16) { "Corrupt IV length: $ivLen" }
            val iv = ByteArray(ivLen)
            dis.readFully(iv)

            val encLen = dis.readInt()
            require(encLen > 0) { "Corrupt chunk length: $encLen" }
            val encrypted = ByteArray(encLen)
            dis.readFully(encrypted)

            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD("$aadPrefix#$chunkIndex".toByteArray(Charsets.UTF_8))
            val decrypted = cipher.doFinal(encrypted)
            output.write(decrypted)
            totalPlainBytes += decrypted.size
            chunkIndex++
        }

        output.flush()
        return totalPlainBytes
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val CHUNK_SIZE = 64 * 1024
        private val STREAM_MAGIC = byteArrayOf('K'.code.toByte(), 'A'.code.toByte(), 'L'.code.toByte(), 'A'.code.toByte(), 1)
    }
}

class AndroidKeyStoreVaultCipher(
    private val alias: String = "kala_vault_master_v1"
) : BaseAesGcmVaultCipher() {

    override fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(alias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}

/**
 * Pure-JVM AES-256-GCM cipher for deterministic unit testing.
 */
class SoftwareAesGcmVaultCipher(
    rawKeyBytes: ByteArray = ByteArray(32).also { SecureRandom().nextBytes(it) }
) : BaseAesGcmVaultCipher() {
    private val key = SecretKeySpec(rawKeyBytes, "AES")
    override fun secretKey(): SecretKey = key
}
