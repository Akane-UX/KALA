package com.akane.kala.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.akane.kala.data.model.CapsuleAttachment
import com.akane.kala.data.model.CapsuleContent
import com.akane.kala.data.model.MediaType
import com.akane.kala.ui.components.AudioAttachmentCard
import com.akane.kala.ui.components.PhotoAttachmentCard
import com.akane.kala.ui.components.VideoAttachmentCard
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReadCapsuleScreen(
    content: CapsuleContent,
    resolvedMedia: Map<String, File>,
    isDecryptingMedia: Boolean,
    onKeep: () -> Unit,
    onBurn: (String) -> Unit
) {
    var showBurnDialog by remember { mutableStateOf(false) }
    var revealed by remember { mutableStateOf(false) }

    LaunchedEffect(content.header.id) {
        revealed = true
    }

    // Gentle momentum reveal when wax seal opens
    val revealScale by animateFloatAsState(
        targetValue = if (revealed) 1f else 0.94f,
        animationSpec = spring(
            dampingRatio = 0.82f,
            stiffness = Spring.StiffnessLow
        ),
        label = "letterRevealScale"
    )
    val revealAlpha by animateFloatAsState(
        targetValue = if (revealed) 1f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "letterRevealAlpha"
    )

    val sealedDate = remember(content.header.sealedAtWallMs) {
        SimpleDateFormat("d MMMM yyyy, HH:mm", Locale("id", "ID")).format(Date(content.header.sealedAtWallMs))
    }
    val daysAgo = remember(content.header.sealedAtWallMs) {
        ((System.currentTimeMillis() - content.header.sealedAtWallMs) / 86_400_000L).coerceAtLeast(0L)
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .graphicsLayer {
                    scaleX = revealScale
                    scaleY = revealScale
                    alpha = revealAlpha
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onKeep) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                        contentDescription = "Kembali"
                    )
                }
                Text(
                    text = "Kapsul Terbuka",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = content.header.title,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = if (daysAgo > 0L) {
                            "Ditulis $daysAgo hari lalu · $sealedDate"
                        } else {
                            "Ditulis pada $sealedDate"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (content.messageText.isNotBlank()) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 1.dp,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = content.messageText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(20.dp)
                        )
                    }
                }

                if (content.attachments.isNotEmpty()) {
                    Text(
                        text = "Lampiran (${content.attachments.size})",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    if (isDecryptingMedia && resolvedMedia.isEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            Text("Menyiapkan media terenkripsi...", style = MaterialTheme.typography.bodyMedium)
                        }
                    }

                    content.attachments.forEach { attachment: CapsuleAttachment ->
                        val localFile = resolvedMedia[attachment.id]
                        if (localFile != null && localFile.exists()) {
                            when (attachment.type) {
                                MediaType.PHOTO -> PhotoAttachmentCard(
                                    file = localFile,
                                    title = attachment.originalName
                                )
                                MediaType.VIDEO -> VideoAttachmentCard(
                                    file = localFile,
                                    title = attachment.originalName
                                )
                                MediaType.AUDIO -> AudioAttachmentCard(
                                    file = localFile,
                                    title = attachment.originalName
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }

            // Footer: Burn (only available after unlocked) & Keep
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = { showBurnDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.height(50.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.LocalFireDepartment,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Bakar")
                }

                Button(
                    onClick = onKeep,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text("Simpan di Arsip")
                }
            }
        }
    }

    if (showBurnDialog) {
        AlertDialog(
            onDismissRequest = { showBurnDialog = false },
            title = { Text("Bakar kapsul ini?") },
            text = {
                Text("Pesan dan seluruh salinan foto, video, serta musik di dalam kapsul ini akan dihapus permanen dan tidak dapat dikembalikan.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showBurnDialog = false
                        onBurn(content.header.id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Bakar Permanen")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBurnDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}
