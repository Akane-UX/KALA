package com.akane.kala.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.akane.kala.MainActivity
import com.akane.kala.data.model.CapsuleHeader
import com.akane.kala.data.time.TimeLockPolicy

class CapsuleAlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager =
        context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun canScheduleExactAlarms(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun scheduleArrival(header: CapsuleHeader) {
        val requestCode = CapsuleNotificationManager.notificationIdFor(header.id)
        val alarmIntent = Intent(context, CapsuleAlarmReceiver::class.java).apply {
            action = CapsuleAlarmReceiver.ACTION_CAPSULE_ARRIVED
            putExtra(CapsuleNotificationManager.EXTRA_OPEN_CAPSULE_ID, header.id)
        }
        val alarmPendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            alarmIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val showIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(CapsuleNotificationManager.EXTRA_OPEN_CAPSULE_ID, header.id)
        }
        val showPendingIntent = PendingIntent.getActivity(
            context,
            requestCode + 20_000,
            showIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        try {
            if (canScheduleExactAlarms()) {
                // setAlarmClock pierces Doze mode and prioritizes immediate wake-up.
                val clockInfo = AlarmManager.AlarmClockInfo(header.unlockAtWallMs, showPendingIntent)
                alarmManager.setAlarmClock(clockInfo, alarmPendingIntent)
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    header.unlockAtWallMs,
                    alarmPendingIntent
                )
            }
        } catch (_: SecurityException) {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                header.unlockAtWallMs,
                alarmPendingIntent
            )
        }

        schedulePersistenceExpiry(header)
    }

    fun schedulePersistenceExpiry(header: CapsuleHeader) {
        val expireAtMs = header.unlockAtWallMs + TimeLockPolicy.NOTIFICATION_PERSISTENCE_MS
        val requestCode = CapsuleNotificationManager.notificationIdFor(header.id) + 30_000
        val expireIntent = Intent(context, CapsuleAlarmReceiver::class.java).apply {
            action = CapsuleAlarmReceiver.ACTION_EXPIRE_PERSISTENT
            putExtra(CapsuleNotificationManager.EXTRA_OPEN_CAPSULE_ID, header.id)
        }
        val expirePendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            expireIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            expireAtMs,
            expirePendingIntent
        )
    }

    fun cancelForCapsule(capsuleId: String) {
        val requestCode = CapsuleNotificationManager.notificationIdFor(capsuleId)
        val alarmIntent = Intent(context, CapsuleAlarmReceiver::class.java).apply {
            action = CapsuleAlarmReceiver.ACTION_CAPSULE_ARRIVED
        }
        val pending = PendingIntent.getBroadcast(
            context,
            requestCode,
            alarmIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            alarmManager.cancel(pending)
        }
    }
}
