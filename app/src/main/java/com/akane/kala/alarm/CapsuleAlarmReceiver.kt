package com.akane.kala.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.akane.kala.KalaApp
import com.akane.kala.MainActivity
import com.akane.kala.data.model.LockStatus
import com.akane.kala.data.time.TimeLockPolicy

class CapsuleAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as? KalaApp ?: return
        val repo = app.repository
        val notifier = app.notificationManager
        val scheduler = app.alarmScheduler

        when (intent.action) {
            ACTION_CAPSULE_ARRIVED -> {
                val capsuleId = intent.getStringExtra(CapsuleNotificationManager.EXTRA_OPEN_CAPSULE_ID) ?: return
                val header = repo.getHeader(capsuleId) ?: return
                val status = repo.getLockStatus(header)

                if (status is LockStatus.Locked) {
                    // Clock tamper or early trigger: reschedule instead of unlocking early.
                    scheduler.scheduleArrival(header)
                    return
                }

                repo.markDelivered(capsuleId)
                notifier.showArrivalNotification(
                    header = header,
                    nowWallMs = app.timeProvider.currentWallMs(),
                    silentRepost = false
                )

                // Directly launch MainActivity to open and display the arrived capsule.
                // Works immediately when overlay permission is granted or app is active;
                // FullScreenIntent handles lockscreen/background arrival.
                val launchIntent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT
                    putExtra(CapsuleNotificationManager.EXTRA_OPEN_CAPSULE_ID, capsuleId)
                    putExtra(CapsuleNotificationManager.EXTRA_FROM_ARRIVAL_ALARM, true)
                }
                if (Settings.canDrawOverlays(context)) {
                    runCatching { context.startActivity(launchIntent) }
                }
            }

            ACTION_NOTIFICATION_DISMISSED -> {
                val capsuleId = intent.getStringExtra(CapsuleNotificationManager.EXTRA_OPEN_CAPSULE_ID) ?: return
                val header = repo.getHeader(capsuleId) ?: return
                val now = app.timeProvider.currentWallMs()
                if (TimeLockPolicy.isNotificationLocked(header.unlockAtWallMs, now)) {
                    notifier.showArrivalNotification(
                        header = header,
                        nowWallMs = now,
                        silentRepost = true
                    )
                }
            }

            ACTION_EXPIRE_PERSISTENT -> {
                val capsuleId = intent.getStringExtra(CapsuleNotificationManager.EXTRA_OPEN_CAPSULE_ID) ?: return
                val header = repo.getHeader(capsuleId) ?: return
                notifier.expirePersistentLock(header, app.timeProvider.currentWallMs())
            }

            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                val now = app.timeProvider.currentWallMs()
                for (header in repo.listHeaders()) {
                    if (header.isOpened) continue
                    val status = repo.getLockStatus(header)
                    if (status is LockStatus.ReadyToOpen && !header.delivered) {
                        repo.markDelivered(header.id)
                        notifier.showArrivalNotification(header, now, silentRepost = false)
                    } else if (status is LockStatus.Locked) {
                        scheduler.scheduleArrival(header)
                    }
                }
            }
        }
    }

    companion object {
        const val ACTION_CAPSULE_ARRIVED = "com.akane.kala.ACTION_CAPSULE_ARRIVED"
        const val ACTION_NOTIFICATION_DISMISSED = "com.akane.kala.ACTION_NOTIFICATION_DISMISSED"
        const val ACTION_EXPIRE_PERSISTENT = "com.akane.kala.ACTION_EXPIRE_PERSISTENT"
    }
}
