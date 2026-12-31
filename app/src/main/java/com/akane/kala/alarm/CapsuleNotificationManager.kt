package com.akane.kala.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.akane.kala.MainActivity
import com.akane.kala.data.model.CapsuleHeader
import com.akane.kala.data.time.TimeLockPolicy
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CapsuleNotificationManager(private val context: Context) {

    private val notificationManager: NotificationManager =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    fun ensureChannels() {
        val defaultSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)

        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        val arrivalChannel = NotificationChannel(
            CHANNEL_ARRIVAL,
            "Kedatangan Kapsul Waktu",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifikasi prioritas saat kapsul waktu tiba, menembus mode Jangan Ganggu."
            setBypassDnd(true)
            enableVibration(true)
            vibrationPattern = longArrayOf(0L, 280L, 140L, 380L)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(defaultSound, audioAttrs)
        }

        val silentPersistChannel = NotificationChannel(
            CHANNEL_PERSIST_SILENT,
            "Pengingat Kapsul Hari Ini",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Menjaga notifikasi kapsul tetap terlihat selama 24 jam tanpa berdering ulang."
            setBypassDnd(true)
            enableVibration(false)
            setSound(null, null)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }

        notificationManager.createNotificationChannel(arrivalChannel)
        notificationManager.createNotificationChannel(silentPersistChannel)
    }

    fun showArrivalNotification(
        header: CapsuleHeader,
        nowWallMs: Long,
        silentRepost: Boolean = false
    ) {
        ensureChannels()
        val isLockedForDay = TimeLockPolicy.isNotificationLocked(header.unlockAtWallMs, nowWallMs)
        val notificationId = notificationIdFor(header.id)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_SINGLE_TOP or
                Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_CAPSULE_ID, header.id)
            putExtra(EXTRA_FROM_ARRIVAL_ALARM, !silentRepost)
        }

        val contentPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val sealedDate = SimpleDateFormat("d MMM yyyy", Locale("id", "ID"))
            .format(Date(header.sealedAtWallMs))

        val title = "Kapsul waktumu telah tiba"
        val body = if (header.title.isNotBlank()) {
            "\"${header.title}\" — ditulis pada $sealedDate. Ketuk untuk membuka."
        } else {
            "Pesan dari dirimu pada $sealedDate siap dibuka."
        }

        val channelId = if (silentRepost) CHANNEL_PERSIST_SILENT else CHANNEL_ARRIVAL
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setPriority(
                if (silentRepost) NotificationCompat.PRIORITY_DEFAULT
                else NotificationCompat.PRIORITY_MAX
            )
            .setContentIntent(contentPendingIntent)
            .setOngoing(isLockedForDay)
            .setAutoCancel(!isLockedForDay)
            .setOnlyAlertOnce(silentRepost)

        if (!silentRepost) {
            builder.setFullScreenIntent(contentPendingIntent, true)
            triggerDeviceRespectfulHapticAlert()
        }

        // Android 14+ allows swiping ongoing notifications; re-post silently while inside 24h lock window.
        if (isLockedForDay) {
            val deleteIntent = Intent(context, CapsuleAlarmReceiver::class.java).apply {
                action = CapsuleAlarmReceiver.ACTION_NOTIFICATION_DISMISSED
                putExtra(EXTRA_OPEN_CAPSULE_ID, header.id)
            }
            val deletePendingIntent = PendingIntent.getBroadcast(
                context,
                notificationId + 10_000,
                deleteIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.setDeleteIntent(deletePendingIntent)
        }

        val notification = builder.build()
        if (isLockedForDay) {
            notification.flags = notification.flags or Notification.FLAG_NO_CLEAR or Notification.FLAG_ONGOING_EVENT
        }

        try {
            notificationManager.notify(notificationId, notification)
        } catch (_: SecurityException) {
            // POST_NOTIFICATIONS not granted yet; user can grant via permission banner.
        }
    }

    fun expirePersistentLock(header: CapsuleHeader, nowWallMs: Long) {
        // Re-post without ongoing/no-clear so the notification becomes dismissible after 24h.
        showArrivalNotification(header = header, nowWallMs = nowWallMs, silentRepost = true)
    }

    fun cancelNotification(capsuleId: String) {
        notificationManager.cancel(notificationIdFor(capsuleId))
    }

    fun hasDndPolicyAccess(): Boolean = notificationManager.isNotificationPolicyAccessGranted

    fun canUseFullScreenIntent(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            notificationManager.canUseFullScreenIntent()
        } else {
            true
        }
    }

    private fun triggerDeviceRespectfulHapticAlert() {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val ringerMode = audioManager.ringerMode
        // Respect device setting: silent mode stays silent; vibrate or normal vibrates.
        if (ringerMode == AudioManager.RINGER_MODE_SILENT) return

        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
        } ?: return

        if (vibrator.hasVibrator()) {
            vibrator.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0L, 260L, 140L, 360L), -1)
            )
        }
    }

    companion object {
        const val CHANNEL_ARRIVAL = "kala_capsule_arrival_v1"
        const val CHANNEL_PERSIST_SILENT = "kala_capsule_persist_silent_v1"
        const val EXTRA_OPEN_CAPSULE_ID = "extra_open_capsule_id"
        const val EXTRA_FROM_ARRIVAL_ALARM = "extra_from_arrival_alarm"

        fun notificationIdFor(capsuleId: String): Int {
            return (capsuleId.hashCode() and 0x7FFFFFFF) % 900_000 + 1_000
        }
    }
}
