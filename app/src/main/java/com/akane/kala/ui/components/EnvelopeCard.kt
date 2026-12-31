package com.akane.kala.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.HourglassBottom
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.Photo
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.akane.kala.data.model.CapsuleHeader
import com.akane.kala.data.model.LockStatus
import com.akane.kala.data.time.TimeLockPolicy
import com.akane.kala.ui.theme.KalaColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun EnvelopeCard(
    header: CapsuleHeader,
    lockStatus: LockStatus,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    // Apple Fluid Interfaces: instant press response, critically damped return
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.975f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "envelopePressScale"
    )

    val colors = MaterialTheme.colorScheme
    val isReady = lockStatus is LockStatus.ReadyToOpen
    val isOpened = lockStatus is LockStatus.Opened

    val sealedDateShort = remember(header.sealedAtWallMs) {
        SimpleDateFormat("d MMM\nyyyy", Locale("id", "ID")).format(Date(header.sealedAtWallMs))
    }
    val unlockDateLong = remember(header.unlockAtWallMs) {
        SimpleDateFormat("EEEE, d MMM yyyy · HH:mm", Locale("id", "ID")).format(Date(header.unlockAtWallMs))
    }

    val shape = RoundedCornerShape(18.dp)
    val stripeCoral = KalaColors.AirmailCoral
    val stripeSky = KalaColors.AirmailSky
    val flapOverlay = colors.onSurface.copy(alpha = 0.05f)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            ),
        shape = shape,
        color = if (isReady) colors.primaryContainer else colors.surface,
        tonalElevation = if (isReady) 4.dp else 1.dp
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .border(
                    width = if (isReady) 1.5.dp else 1.dp,
                    color = if (isReady) colors.primary.copy(alpha = 0.7f) else colors.outline.copy(alpha = 0.5f),
                    shape = shape
                )
                .drawBehind {
                    // Subtle airmail diagonal stripes at top and bottom edges
                    val stripeHeight = 5.dp.toPx()
                    val step = 22.dp.toPx()
                    var x = -stripeHeight
                    var idx = 0
                    while (x < size.width + step) {
                        val color = if (idx % 2 == 0) stripeCoral else stripeSky
                        val topPath = Path().apply {
                            moveTo(x, 0f)
                            lineTo(x + step * 0.55f, 0f)
                            lineTo(x + step * 0.35f, stripeHeight)
                            lineTo(x - step * 0.2f, stripeHeight)
                            close()
                        }
                        drawPath(topPath, color = color.copy(alpha = 0.75f))

                        val bottomY = size.height - stripeHeight
                        val bottomPath = Path().apply {
                            moveTo(x, bottomY)
                            lineTo(x + step * 0.55f, bottomY)
                            lineTo(x + step * 0.35f, size.height)
                            lineTo(x - step * 0.2f, size.height)
                            close()
                        }
                        drawPath(bottomPath, color = color.copy(alpha = 0.55f))
                        x += step
                        idx++
                    }

                    // Envelope flap triangle when ready to open
                    if (isReady) {
                        val flapPath = Path().apply {
                            moveTo(0f, stripeHeight)
                            lineTo(size.width / 2f, size.height * 0.56f)
                            lineTo(size.width, stripeHeight)
                            close()
                        }
                        drawPath(flapPath, color = flapOverlay)
                    }
                }
                .padding(horizontal = 18.dp, vertical = 20.dp)
        ) {
            if (isReady) {
                ReadyEnvelopeBody(
                    header = header,
                    sealedDateShort = sealedDateShort
                )
            } else {
                StandardEnvelopeBody(
                    header = header,
                    lockStatus = lockStatus,
                    isOpened = isOpened,
                    sealedDateShort = sealedDateShort,
                    unlockDateLong = unlockDateLong
                )
            }
        }
    }
}

@Composable
private fun ReadyEnvelopeBody(
    header: CapsuleHeader,
    sealedDateShort: String
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = header.title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(14.dp))

        // Tactile Wax Seal
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(KalaColors.WaxTerracotta)
                .border(2.dp, Color.White.copy(alpha = 0.35f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Outlined.HourglassBottom,
                contentDescription = "Segel lilin siap dibuka",
                tint = KalaColors.NavyDeep,
                modifier = Modifier.size(26.dp)
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = "Waktunya tiba. Ketuk untuk membuka",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Disegel ${sealedDateShort.replace("\n", " ")}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (header.totalAttachments > 0) {
            Spacer(modifier = Modifier.height(10.dp))
            AttachmentSummaryRow(header = header)
        }
    }
}

@Composable
private fun StandardEnvelopeBody(
    header: CapsuleHeader,
    lockStatus: LockStatus,
    isOpened: Boolean,
    sealedDateShort: String,
    unlockDateLong: String
) {
    val colors = MaterialTheme.colorScheme

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Untuk: diriku",
                    style = MaterialTheme.typography.labelMedium.copy(fontStyle = FontStyle.Italic),
                    color = colors.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = header.title,
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            // Postmark date circle
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .border(
                        width = 1.dp,
                        color = colors.outline,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = sealedDateShort,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 2
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Status line
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (isOpened) Icons.Outlined.MarkEmailRead else Icons.Outlined.Lock,
                contentDescription = null,
                tint = if (isOpened) colors.secondary else colors.primary,
                modifier = Modifier.size(16.dp)
            )
            val statusText = when (lockStatus) {
                is LockStatus.Locked -> {
                    if (lockStatus.isClockTampered) {
                        "Jam berubah · tetap terkunci"
                    } else if (header.isSurprise) {
                        "Terbuka saat tak terduga"
                    } else {
                        TimeLockPolicy.formatRemainingHuman(lockStatus.remainingMs)
                    }
                }
                is LockStatus.Opened -> "Sudah dibuka · ketuk untuk baca"
                LockStatus.ReadyToOpen -> "Waktunya tiba"
            }
            Text(
                text = statusText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isOpened) colors.secondary else colors.onSurface
            )
        }

        if (!header.isSurprise || isOpened) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = unlockDateLong,
                style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant
            )
        }

        if (header.totalAttachments > 0) {
            Spacer(modifier = Modifier.height(12.dp))
            AttachmentSummaryRow(header = header)
        }
    }
}

@Composable
private fun AttachmentSummaryRow(header: CapsuleHeader) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (header.photoCount > 0) {
            MediaCountPill(icon = Icons.Outlined.Photo, count = header.photoCount, label = "foto")
        }
        if (header.videoCount > 0) {
            MediaCountPill(icon = Icons.Outlined.Videocam, count = header.videoCount, label = "video")
        }
        if (header.audioCount > 0) {
            MediaCountPill(icon = Icons.Outlined.Audiotrack, count = header.audioCount, label = "musik")
        }
    }
}

@Composable
private fun MediaCountPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    count: Int,
    label: String
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = "$count $label",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
