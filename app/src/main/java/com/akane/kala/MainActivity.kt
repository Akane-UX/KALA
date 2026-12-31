package com.akane.kala

import android.Manifest
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.akane.kala.alarm.CapsuleNotificationManager
import com.akane.kala.data.model.CapsuleContent
import com.akane.kala.data.model.CapsuleLockedException
import com.akane.kala.data.model.LockStatus
import com.akane.kala.data.model.PendingAttachmentInput
import com.akane.kala.data.time.TimeLockPolicy
import com.akane.kala.ui.screens.ArrivalPermissionState
import com.akane.kala.ui.screens.CapsuleListItem
import com.akane.kala.ui.screens.ComposeCapsuleScreen
import com.akane.kala.ui.screens.HomeScreen
import com.akane.kala.ui.screens.ReadCapsuleScreen
import com.akane.kala.ui.theme.KalaTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private sealed class KalaRoute {
    data object Home : KalaRoute()
    data object Compose : KalaRoute()
    data class Read(val content: CapsuleContent) : KalaRoute()
}

class MainActivity : ComponentActivity() {

    private var pendingArrivalCapsuleId by mutableStateOf<String?>(null)
    private var resumeTick by mutableIntStateOf(0)

    private val requestNotificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            resumeTick++
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureLockscreenDisplay()
        handleIncomingIntent(intent)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }

        val app = application as KalaApp

        setContent {
            var darkTheme by remember { mutableStateOf(true) }
            var route by remember { mutableStateOf<KalaRoute>(KalaRoute.Home) }
            var listItems by remember { mutableStateOf<List<CapsuleListItem>>(emptyList()) }
            var isSealing by remember { mutableStateOf(false) }
            var composeError by remember { mutableStateOf<String?>(null) }
            var resolvedMedia by remember { mutableStateOf<Map<String, File>>(emptyMap()) }
            var isDecryptingMedia by remember { mutableStateOf(false) }
            var showPermissionDialog by remember { mutableStateOf(false) }

            val snackbarHostState = remember { SnackbarHostState() }
            val scope = rememberCoroutineScope()
            val haptic = LocalHapticFeedback.current

            val permissionState = remember(resumeTick) { computePermissionState(app) }

            fun refreshList() {
                scope.launch {
                    val items = withContext(Dispatchers.IO) {
                        app.repository.listHeaders().map { header ->
                            CapsuleListItem(header, app.repository.getLockStatus(header))
                        }
                    }
                    listItems = items
                }
            }

            fun openCapsuleById(capsuleId: String) {
                scope.launch {
                    try {
                        val content = withContext(Dispatchers.IO) {
                            app.repository.openCapsule(capsuleId)
                        }
                        resolvedMedia = emptyMap()
                        route = KalaRoute.Read(content)
                        refreshList()

                        if (content.attachments.isNotEmpty()) {
                            isDecryptingMedia = true
                            val files = withContext(Dispatchers.IO) {
                                buildMap {
                                    for (att in content.attachments) {
                                        runCatching {
                                            put(att.id, app.repository.resolveUnlockedMediaFile(capsuleId, att.id))
                                        }
                                    }
                                }
                            }
                            resolvedMedia = files
                            isDecryptingMedia = false
                        }
                    } catch (locked: CapsuleLockedException) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val msg = if (locked.isClockTampered) {
                            locked.message ?: "Jam perangkat berubah. Kapsul tetap terkunci."
                        } else {
                            TimeLockPolicy.formatRemainingHuman(locked.remainingMs)
                        }
                        snackbarHostState.showSnackbar(msg)
                    } catch (t: Throwable) {
                        snackbarHostState.showSnackbar(t.message ?: "Gagal membuka kapsul.")
                    }
                }
            }

            // Refresh periodically so countdowns and ReadyToOpen state update live
            LaunchedEffect(resumeTick) {
                refreshList()
                while (true) {
                    delay(15_000L)
                    refreshList()
                }
            }

            // Auto-open capsule when launched from Arrival Alarm / Notification
            LaunchedEffect(pendingArrivalCapsuleId) {
                val targetId = pendingArrivalCapsuleId ?: return@LaunchedEffect
                pendingArrivalCapsuleId = null
                openCapsuleById(targetId)
            }

            KalaTheme(darkTheme = darkTheme) {
                when (val current = route) {
                    KalaRoute.Home -> {
                        HomeScreen(
                            items = listItems,
                            darkTheme = darkTheme,
                            permissionState = permissionState,
                            snackbarHostState = snackbarHostState,
                            onToggleTheme = { darkTheme = !darkTheme },
                            onComposeClick = {
                                composeError = null
                                route = KalaRoute.Compose
                            },
                            onCapsuleClick = { item ->
                                when (val st = item.status) {
                                    is LockStatus.Locked -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        scope.launch {
                                            val text = when {
                                                st.isClockTampered -> st.tamperReason ?: "Jam berubah · kapsul tetap terkunci."
                                                item.header.isSurprise -> "Kapsul kejutan masih tersegel. Terbuka saat tak terduga."
                                                else -> "${TimeLockPolicy.formatRemainingHuman(st.remainingMs)}. Tidak bisa dibuka, diedit, atau dihapus."
                                            }
                                            snackbarHostState.showSnackbar(text)
                                        }
                                    }
                                    is LockStatus.ReadyToOpen,
                                    is LockStatus.Opened -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        openCapsuleById(item.header.id)
                                    }
                                }
                            },
                            onConfigurePermissions = { showPermissionDialog = true }
                        )
                    }

                    KalaRoute.Compose -> {
                        ComposeCapsuleScreen(
                            isSealing = isSealing,
                            errorMessage = composeError,
                            onBack = { route = KalaRoute.Home },
                            onSeal = { title, message, preset, customMs, draftMedia ->
                                scope.launch {
                                    isSealing = true
                                    composeError = null
                                    try {
                                        val nowWall = app.timeProvider.currentWallMs()
                                        val unlockAt = TimeLockPolicy.computeUnlockAtMs(
                                            preset = preset,
                                            customTimestampMs = customMs,
                                            nowWallMs = nowWall
                                        )
                                        val inputs = draftMedia.map { draft ->
                                            PendingAttachmentInput(
                                                type = draft.type,
                                                originalName = draft.displayName,
                                                mimeType = draft.mimeType,
                                                openStream = {
                                                    contentResolver.openInputStream(draft.uri)
                                                        ?: throw IllegalStateException("Tidak dapat membaca berkas ${draft.displayName}")
                                                }
                                            )
                                        }
                                        val header = withContext(Dispatchers.IO) {
                                            app.repository.sealCapsule(
                                                title = title,
                                                messageText = message,
                                                unlockAtWallMs = unlockAt,
                                                isSurprise = preset == com.akane.kala.data.model.SchedulePreset.SURPRISE,
                                                attachments = inputs
                                            )
                                        }
                                        app.alarmScheduler.scheduleArrival(header)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        route = KalaRoute.Home
                                        refreshList()
                                        snackbarHostState.showSnackbar("Kapsul disegel dan disimpan aman secara lokal.")
                                    } catch (t: Throwable) {
                                        composeError = t.message ?: "Gagal menyegel kapsul."
                                    } finally {
                                        isSealing = false
                                    }
                                }
                            }
                        )
                    }

                    is KalaRoute.Read -> {
                        ReadCapsuleScreen(
                            content = current.content,
                            resolvedMedia = resolvedMedia,
                            isDecryptingMedia = isDecryptingMedia,
                            onKeep = {
                                route = KalaRoute.Home
                                refreshList()
                            },
                            onBurn = { id ->
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) {
                                            app.repository.burnCapsule(id)
                                        }
                                        app.alarmScheduler.cancelForCapsule(id)
                                        app.notificationManager.cancelNotification(id)
                                        route = KalaRoute.Home
                                        refreshList()
                                        snackbarHostState.showSnackbar("Kapsul telah dibakar permanen.")
                                    } catch (t: Throwable) {
                                        snackbarHostState.showSnackbar(t.message ?: "Gagal menghapus kapsul.")
                                    }
                                }
                            }
                        )
                    }
                }

                if (showPermissionDialog) {
                    PermissionSetupDialog(
                        state = permissionState,
                        onDismiss = { showPermissionDialog = false },
                        onRequestNotification = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                requestNotificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        onOpenExactAlarm = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM))
                            }
                        },
                        onOpenDndAccess = {
                            startActivity(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
                        },
                        onOpenFullScreenIntent = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                                startActivity(
                                    Intent(
                                        Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT,
                                        Uri.parse("package:$packageName")
                                    )
                                )
                            }
                        },
                        onOpenOverlay = {
                            startActivity(
                                Intent(
                                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                    Uri.parse("package:$packageName")
                                )
                            )
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val capsuleId = intent?.getStringExtra(CapsuleNotificationManager.EXTRA_OPEN_CAPSULE_ID)
        if (!capsuleId.isNullOrBlank()) {
            pendingArrivalCapsuleId = capsuleId
            if (intent.getBooleanExtra(CapsuleNotificationManager.EXTRA_FROM_ARRIVAL_ALARM, false)) {
                val km = getSystemService(KEYGUARD_SERVICE) as? KeyguardManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    km?.requestDismissKeyguard(this, null)
                }
            }
        }
    }

    private fun configureLockscreenDisplay() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
    }

    private fun computePermissionState(app: KalaApp): ArrivalPermissionState {
        val hasNotif = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        return ArrivalPermissionState(
            hasNotifications = hasNotif,
            hasExactAlarm = app.alarmScheduler.canScheduleExactAlarms(),
            hasDndBypass = app.notificationManager.hasDndPolicyAccess(),
            hasFullScreenIntent = app.notificationManager.canUseFullScreenIntent(),
            hasOverlayAutoLaunch = Settings.canDrawOverlays(this)
        )
    }
}

@Composable
private fun PermissionSetupDialog(
    state: ArrivalPermissionState,
    onDismiss: () -> Unit,
    onRequestNotification: () -> Unit,
    onOpenExactAlarm: () -> Unit,
    onOpenDndAccess: () -> Unit,
    onOpenFullScreenIntent: () -> Unit,
    onOpenOverlay: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Izin Kedatangan Kapsul") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Aktifkan izin berikut agar kapsul tepat waktu, langsung membuka aplikasi, dan menembus mode Jangan Ganggu.",
                    style = MaterialTheme.typography.bodyMedium
                )
                PermissionRow("Notifikasi", state.hasNotifications, onRequestNotification)
                PermissionRow("Alarm Tepat Waktu", state.hasExactAlarm, onOpenExactAlarm)
                PermissionRow("Tembus Jangan Ganggu (DND)", state.hasDndBypass, onOpenDndAccess)
                PermissionRow("Layar Penuh Saat Tiba", state.hasFullScreenIntent, onOpenFullScreenIntent)
                PermissionRow("Buka Otomatis (Tampil di Atas)", state.hasOverlayAutoLaunch, onOpenOverlay)
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Selesai")
            }
        }
    )
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onAction: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        if (granted) {
            Text(
                text = "Aktif",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            TextButton(onClick = onAction) {
                Text("Izinkan")
            }
        }
    }
}
