package com.akane.kala

import android.app.Application
import com.akane.kala.alarm.CapsuleAlarmScheduler
import com.akane.kala.alarm.CapsuleNotificationManager
import com.akane.kala.data.repository.CapsuleRepository
import com.akane.kala.data.security.AndroidKeyStoreVaultCipher
import com.akane.kala.data.storage.IsolatedMediaStore
import com.akane.kala.data.storage.SqliteCapsuleStore
import com.akane.kala.data.time.SystemTimeProvider
import com.akane.kala.data.time.TimeProvider
import java.io.File

class KalaApp : Application() {

    val timeProvider: TimeProvider by lazy { SystemTimeProvider() }

    val mediaStore: IsolatedMediaStore by lazy {
        IsolatedMediaStore(
            vaultRootDir = File(filesDir, "kala_vault"),
            previewCacheRootDir = File(cacheDir, "kala_preview")
        )
    }

    val capsuleStore: SqliteCapsuleStore by lazy { SqliteCapsuleStore(this) }

    val repository: CapsuleRepository by lazy {
        CapsuleRepository(
            store = capsuleStore,
            mediaStore = mediaStore,
            cipher = AndroidKeyStoreVaultCipher(),
            timeProvider = timeProvider
        )
    }

    val notificationManager: CapsuleNotificationManager by lazy {
        CapsuleNotificationManager(this)
    }

    val alarmScheduler: CapsuleAlarmScheduler by lazy {
        CapsuleAlarmScheduler(this)
    }

    override fun onCreate() {
        super.onCreate()
        notificationManager.ensureChannels()
        repository.syncClockWatermark()
    }
}
