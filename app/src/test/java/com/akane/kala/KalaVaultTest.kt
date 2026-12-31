package com.akane.kala

import com.akane.kala.data.model.CapsuleHeader
import com.akane.kala.data.model.CapsuleLockedException
import com.akane.kala.data.model.LockStatus
import com.akane.kala.data.model.MediaType
import com.akane.kala.data.model.PendingAttachmentInput
import com.akane.kala.data.model.SchedulePreset
import com.akane.kala.data.model.StoredCapsuleRecord
import com.akane.kala.data.repository.CapsuleRepository
import com.akane.kala.data.security.SoftwareAesGcmVaultCipher
import com.akane.kala.data.storage.CapsuleStore
import com.akane.kala.data.storage.IsolatedMediaStore
import com.akane.kala.data.time.TimeLockPolicy
import com.akane.kala.data.time.TimeProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.Calendar
import java.util.Random

class FakeTimeProvider(
    var wallMs: Long,
    var elapsedMs: Long
) : TimeProvider {
    override fun currentWallMs(): Long = wallMs
    override fun elapsedRealtimeMs(): Long = elapsedMs

    fun advanceBoth(deltaMs: Long) {
        wallMs += deltaMs
        elapsedMs += deltaMs
    }
}

class InMemoryCapsuleStore : CapsuleStore {
    private val records = linkedMapOf<String, StoredCapsuleRecord>()
    private var maxSeenWallMs: Long = 0L

    override fun insertCapsule(record: StoredCapsuleRecord) {
        records[record.header.id] = record
    }

    override fun getAllHeaders(): List<CapsuleHeader> =
        records.values.map { it.header }.sortedBy { it.unlockAtWallMs }

    override fun getRecord(capsuleId: String): StoredCapsuleRecord? = records[capsuleId]

    override fun markDelivered(capsuleId: String) {
        val r = records[capsuleId] ?: return
        records[capsuleId] = r.copy(header = r.header.copy(delivered = true))
    }

    override fun markOpened(capsuleId: String, openedAtWallMs: Long) {
        val r = records[capsuleId] ?: return
        if (r.header.openedAtWallMs == 0L) {
            records[capsuleId] = r.copy(
                header = r.header.copy(openedAtWallMs = openedAtWallMs, delivered = true)
            )
        }
    }

    override fun deleteCapsule(capsuleId: String) {
        records.remove(capsuleId)
    }

    override fun getMaxSeenWallMs(): Long = maxSeenWallMs

    override fun updateMaxSeenWallMs(wallMs: Long) {
        if (wallMs > maxSeenWallMs) maxSeenWallMs = wallMs
    }
}

class KalaVaultTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun createEnv(
        initialWallMs: Long = 1_798_700_000_000L,
        initialElapsedMs: Long = 10_000L
    ): Triple<CapsuleRepository, FakeTimeProvider, IsolatedMediaStore> {
        val vaultDir = tempFolder.newFolder("vault")
        val cacheDir = tempFolder.newFolder("cache")
        val time = FakeTimeProvider(initialWallMs, initialElapsedMs)
        val mediaStore = IsolatedMediaStore(vaultDir, cacheDir)
        val repo = CapsuleRepository(
            store = InMemoryCapsuleStore(),
            mediaStore = mediaStore,
            cipher = SoftwareAesGcmVaultCipher(),
            timeProvider = time
        )
        return Triple(repo, time, mediaStore)
    }

    @Test
    fun strictTimeLock_blocksOpenMediaAndBurnUntilUnlockTime() {
        val (repo, time, _) = createEnv()
        val oneDayMs = 86_400_000L
        val unlockAt = time.wallMs + oneDayMs

        val photoBytes = "FAKE_JPEG_DATA_12345".toByteArray()
        val header = repo.sealCapsule(
            title = "Surat Tahun Depan",
            messageText = "Jangan lupa istirahat.",
            unlockAtWallMs = unlockAt,
            isSurprise = false,
            attachments = listOf(
                PendingAttachmentInput(
                    type = MediaType.PHOTO,
                    originalName = "kenangan.jpg",
                    mimeType = "image/jpeg",
                    openStream = { photoBytes.inputStream() }
                )
            )
        )

        // 1. Before unlock time: openCapsule must throw CapsuleLockedException
        try {
            repo.openCapsule(header.id)
            fail("Expected CapsuleLockedException on openCapsule before unlock time")
        } catch (_: CapsuleLockedException) {
            // expected
        }

        // 2. Before unlock time: burnCapsule must throw CapsuleLockedException
        try {
            repo.burnCapsule(header.id)
            fail("Expected CapsuleLockedException on burnCapsule before unlock time")
        } catch (_: CapsuleLockedException) {
            // expected
        }

        // 3. Advance half a day: still locked
        time.advanceBoth(oneDayMs / 2)
        assertTrue(repo.getLockStatus(header) is LockStatus.Locked)

        // 4. Advance past unlock time: unlocks cleanly
        time.advanceBoth(oneDayMs / 2 + 1_000L)
        assertEquals(LockStatus.ReadyToOpen, repo.getLockStatus(header))

        val opened = repo.openCapsule(header.id)
        assertEquals("Jangan lupa istirahat.", opened.messageText)
        assertEquals(1, opened.attachments.size)
        assertTrue(opened.header.isOpened)

        // 5. After unlock: burnCapsule succeeds and deletes capsule
        repo.burnCapsule(header.id)
        assertTrue(repo.listHeaders().isEmpty())
    }

    @Test
    fun isolatedMediaStorage_survivesDeletionOfOriginalGalleryFiles() {
        val (repo, time, mediaStore) = createEnv()
        val galleryDir = tempFolder.newFolder("gallery")

        val originalPhoto = File(galleryDir, "sunset.jpg").apply {
            writeBytes(ByteArray(128 * 1024) { (it % 251).toByte() })
        }
        val originalVideo = File(galleryDir, "trip.mp4").apply {
            writeBytes(ByteArray(260 * 1024) { ((it * 7) % 253).toByte() })
        }
        val originalAudio = File(galleryDir, "favorite.mp3").apply {
            writeBytes("SECRET_AUDIO_CONTENT_2026".repeat(2000).toByteArray())
        }

        val expectedPhoto = originalPhoto.readBytes()
        val expectedVideo = originalVideo.readBytes()
        val expectedAudio = originalAudio.readBytes()

        val unlockAt = time.wallMs + 3_600_000L
        val header = repo.sealCapsule(
            title = "Album Kenangan",
            messageText = "Semua media ada di sini.",
            unlockAtWallMs = unlockAt,
            isSurprise = false,
            attachments = listOf(
                PendingAttachmentInput(MediaType.PHOTO, "sunset.jpg", "image/jpeg") { originalPhoto.inputStream() },
                PendingAttachmentInput(MediaType.VIDEO, "trip.mp4", "video/mp4") { originalVideo.inputStream() },
                PendingAttachmentInput(MediaType.AUDIO, "favorite.mp3", "audio/mpeg") { originalAudio.inputStream() }
            )
        )

        // Verify .nomedia exists in vault
        assertTrue(File(mediaStore.capsuleDir(header.id).parentFile!!.parentFile!!, ".nomedia").exists())

        // Verify encrypted file on disk does NOT expose plaintext audio string
        val encFiles = mediaStore.capsuleDir(header.id).listFiles()!!.filter { it.name.endsWith(".kala") }
        assertEquals(3, encFiles.size)
        for (encFile in encFiles) {
            val rawText = encFile.readBytes().toString(Charsets.ISO_8859_1)
            assertFalse("Encrypted vault file must not contain plaintext", rawText.contains("SECRET_AUDIO_CONTENT_2026"))
        }

        // DELETE ALL ORIGINAL FILES from gallery!
        assertTrue(originalPhoto.delete())
        assertTrue(originalVideo.delete())
        assertTrue(originalAudio.delete())
        assertFalse(originalPhoto.exists())
        assertFalse(originalVideo.exists())
        assertFalse(originalAudio.exists())

        // Advance time past unlock and verify every decrypted attachment is byte-identical!
        time.advanceBoth(3_605_000L)
        val content = repo.openCapsule(header.id)
        val byType = content.attachments.associateBy { it.type }

        val decryptedPhoto = repo.resolveUnlockedMediaFile(header.id, byType.getValue(MediaType.PHOTO).id)
        val decryptedVideo = repo.resolveUnlockedMediaFile(header.id, byType.getValue(MediaType.VIDEO).id)
        val decryptedAudio = repo.resolveUnlockedMediaFile(header.id, byType.getValue(MediaType.AUDIO).id)

        assertArrayEquals(expectedPhoto, decryptedPhoto.readBytes())
        assertArrayEquals(expectedVideo, decryptedVideo.readBytes())
        assertArrayEquals(expectedAudio, decryptedAudio.readBytes())

        // Burn and ensure vault & preview files are purged
        repo.burnCapsule(header.id)
        assertFalse(decryptedPhoto.exists())
        assertEquals(0, mediaStore.capsuleDir(header.id).listFiles()?.size ?: 0)
    }

    @Test
    fun clockTamperGuard_blocksManualForwardJumpWithoutElapsedDuration() {
        val (repo, time, _) = createEnv()
        val sevenDaysMs = 7L * 86_400_000L
        val header = repo.sealCapsule(
            title = "Uji Anti Curang",
            messageText = "Tidak boleh curang majukan jam.",
            unlockAtWallMs = time.wallMs + sevenDaysMs,
            isSurprise = false,
            attachments = emptyList()
        )

        // User manually jumps wall clock forward 8 days, while elapsedRealtime only moved 10 seconds
        time.wallMs += 8L * 86_400_000L
        time.elapsedMs += 10_000L

        val status = repo.getLockStatus(header)
        assertTrue("Expected Locked with clock tamper detection", status is LockStatus.Locked)
        assertTrue((status as LockStatus.Locked).isClockTampered)

        try {
            repo.openCapsule(header.id)
            fail("Must refuse opening when clock jump is detected")
        } catch (e: CapsuleLockedException) {
            assertTrue(e.isClockTampered)
        }
    }

    @Test
    fun schedulePresets_and24HourNotificationLockWindowWorkCorrectly() {
        // Jan 31, 2026 + 1 month should clamp to Feb 28, 2026 (not March 3)
        val jan31 = Calendar.getInstance().apply {
            clear()
            set(2026, Calendar.JANUARY, 31, 10, 0, 0)
        }.timeInMillis

        val plusOneMonth = TimeLockPolicy.computeUnlockAtMs(
            preset = SchedulePreset.ONE_MONTH,
            customTimestampMs = null,
            nowWallMs = jan31,
            defaultHour = 9
        )
        val cal = Calendar.getInstance().apply { timeInMillis = plusOneMonth }
        assertEquals(2026, cal.get(Calendar.YEAR))
        assertEquals(Calendar.FEBRUARY, cal.get(Calendar.MONTH))
        assertEquals(28, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(9, cal.get(Calendar.HOUR_OF_DAY))

        // Surprise mode must fall within 14..365 days ahead
        val surprise = TimeLockPolicy.computeUnlockAtMs(
            preset = SchedulePreset.SURPRISE,
            customTimestampMs = null,
            nowWallMs = jan31,
            defaultHour = 9,
            random = Random(42L)
        )
        val diffDays = (surprise - jan31) / 86_400_000L
        assertTrue("Surprise days=$diffDays out of bounds", diffDays in 13L..366L)

        // 24-hour notification persistence window
        val unlockAt = 1_800_000_000_000L
        assertFalse(TimeLockPolicy.isNotificationLocked(unlockAt, unlockAt - 1_000L))
        assertTrue(TimeLockPolicy.isNotificationLocked(unlockAt, unlockAt))
        assertTrue(TimeLockPolicy.isNotificationLocked(unlockAt, unlockAt + 12L * 3_600_000L))
        assertTrue(TimeLockPolicy.isNotificationLocked(unlockAt, unlockAt + TimeLockPolicy.NOTIFICATION_PERSISTENCE_MS - 1L))
        assertFalse(TimeLockPolicy.isNotificationLocked(unlockAt, unlockAt + TimeLockPolicy.NOTIFICATION_PERSISTENCE_MS))
    }
}
