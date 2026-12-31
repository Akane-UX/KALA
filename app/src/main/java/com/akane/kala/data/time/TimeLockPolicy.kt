package com.akane.kala.data.time

import com.akane.kala.data.model.CapsuleHeader
import com.akane.kala.data.model.LockStatus
import com.akane.kala.data.model.SchedulePreset
import java.util.Calendar
import java.util.Random

object TimeLockPolicy {
    // Allow minor NTP drift (60 seconds) without falsely flagging clock tampering.
    private const val MONOTONIC_DRIFT_TOLERANCE_MS = 60_000L
    const val NOTIFICATION_PERSISTENCE_MS = 24L * 60L * 60L * 1000L
    const val MIN_FUTURE_LEAD_MS = 30_000L

    fun evaluate(
        header: CapsuleHeader,
        nowWallMs: Long,
        nowElapsedMs: Long,
        maxSeenWallMs: Long
    ): LockStatus {
        if (header.isOpened) {
            return LockStatus.Opened(header.openedAtWallMs)
        }

        // Guard 1: Wall clock rolled backward significantly below max observed timestamp.
        if (maxSeenWallMs > 0L && nowWallMs + MONOTONIC_DRIFT_TOLERANCE_MS < maxSeenWallMs) {
            val effectiveRemaining = (header.unlockAtWallMs - maxSeenWallMs).coerceAtLeast(1_000L)
            return LockStatus.Locked(
                remainingMs = effectiveRemaining,
                isClockTampered = true,
                tamperReason = "Jam perangkat terdeteksi mundur. Kembalikan ke waktu otomatis."
            )
        }

        val wallRemaining = header.unlockAtWallMs - nowWallMs
        if (wallRemaining > 0L) {
            return LockStatus.Locked(remainingMs = wallRemaining)
        }

        // Guard 2: Device has not rebooted since sealing, check monotonic elapsedRealtime.
        // Prevents advancing system clock manually to bypass the seal.
        if (header.sealedAtElapsedMs > 0L && nowElapsedMs >= header.sealedAtElapsedMs) {
            val actualElapsed = nowElapsedMs - header.sealedAtElapsedMs
            val monotonicRemaining = header.requiredDurationMs - actualElapsed
            if (monotonicRemaining > MONOTONIC_DRIFT_TOLERANCE_MS) {
                return LockStatus.Locked(
                    remainingMs = monotonicRemaining,
                    isClockTampered = true,
                    tamperReason = "Perubahan jam sistem terdeteksi. Kapsul tetap terkunci sampai durasi asli terpenuhi."
                )
            }
        }

        return LockStatus.ReadyToOpen
    }

    fun isNotificationLocked(unlockAtWallMs: Long, nowWallMs: Long): Boolean {
        val elapsedSinceArrival = nowWallMs - unlockAtWallMs
        return elapsedSinceArrival in 0L until NOTIFICATION_PERSISTENCE_MS
    }

    fun computeUnlockAtMs(
        preset: SchedulePreset,
        customTimestampMs: Long?,
        nowWallMs: Long,
        defaultHour: Int = 9,
        random: Random = Random()
    ): Long {
        if (preset == SchedulePreset.CUSTOM) {
            val target = customTimestampMs ?: 0L
            require(target >= nowWallMs + MIN_FUTURE_LEAD_MS) {
                "Waktu buka harus di masa depan."
            }
            return target
        }

        val cal = Calendar.getInstance().apply {
            timeInMillis = nowWallMs
        }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        val day = cal.get(Calendar.DAY_OF_MONTH)

        fun atDay(y: Int, m: Int, d: Int): Long {
            return Calendar.getInstance().apply {
                clear()
                set(y, m, d, defaultHour.coerceIn(0, 23), 0, 0)
            }.timeInMillis
        }

        fun addMonthsClamped(monthsToAdd: Int): Long {
            val target = Calendar.getInstance().apply {
                clear()
                set(year, month + monthsToAdd, 1, defaultHour.coerceIn(0, 23), 0, 0)
            }
            val maxDay = target.getActualMaximum(Calendar.DAY_OF_MONTH)
            target.set(Calendar.DAY_OF_MONTH, day.coerceAtMost(maxDay))
            return target.timeInMillis
        }

        return when (preset) {
            SchedulePreset.TOMORROW -> atDay(year, month, day + 1)
            SchedulePreset.ONE_WEEK -> atDay(year, month, day + 7)
            SchedulePreset.ONE_MONTH -> addMonthsClamped(1)
            SchedulePreset.SIX_MONTHS -> addMonthsClamped(6)
            SchedulePreset.ONE_YEAR -> addMonthsClamped(12)
            SchedulePreset.SURPRISE -> {
                val offsetDays = 14 + random.nextInt(352)
                atDay(year, month, day + offsetDays)
            }
            SchedulePreset.CUSTOM -> error("Handled above")
        }
    }

    fun formatRemainingHuman(remainingMs: Long): String {
        if (remainingMs <= 0L) return "Waktunya tiba"
        val totalSeconds = (remainingMs + 999L) / 1000L
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L

        return when {
            days > 1L -> "Terbuka dalam $days hari"
            days == 1L -> if (hours > 0L) "Terbuka dalam 1 hari $hours jam" else "Terbuka besok"
            hours >= 1L -> "Terbuka dalam $hours jam $minutes menit"
            minutes >= 1L -> "Terbuka dalam $minutes menit $seconds detik"
            else -> "Terbuka dalam $seconds detik"
        }
    }
}
