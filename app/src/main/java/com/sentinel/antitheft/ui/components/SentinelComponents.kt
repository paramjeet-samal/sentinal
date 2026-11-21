package com.sentinel.antitheft.ui.components

import android.content.Intent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.sentinel.antitheft.data.EventSeverity
import com.sentinel.antitheft.data.SecurityEventEntity
import com.sentinel.antitheft.data.SecurityEventType
import com.sentinel.antitheft.ui.theme.SentinelAmber
import com.sentinel.antitheft.ui.theme.SentinelAmberContainer
import com.sentinel.antitheft.ui.theme.SentinelCrimson
import com.sentinel.antitheft.ui.theme.SentinelCrimsonContainer
import com.sentinel.antitheft.ui.theme.SentinelCyan
import com.sentinel.antitheft.ui.theme.SentinelCyanContainer
import com.sentinel.antitheft.ui.theme.SentinelEmerald
import com.sentinel.antitheft.ui.theme.SentinelEmeraldContainer
import com.sentinel.antitheft.ui.theme.SentinelOutline
import com.sentinel.antitheft.ui.theme.SentinelSurface
import com.sentinel.antitheft.ui.theme.SentinelSurfaceElevated
import com.sentinel.antitheft.ui.theme.SentinelSurfaceHighest
import com.sentinel.antitheft.ui.theme.SentinelTextMuted
import com.sentinel.antitheft.ui.theme.SentinelTextPrimary
import com.sentinel.antitheft.ui.theme.SentinelTextSecondary
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StatusPill(
    label: String,
    color: Color,
    containerColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = containerColor,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(color)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun SentinelReadinessRing(
    score: Int,
    isAlarmActive: Boolean,
    modifier: Modifier = Modifier
) {
    val accentColor = when {
        isAlarmActive -> SentinelCrimson
        score >= 80 -> SentinelEmerald
        score >= 45 -> SentinelCyan
        else -> SentinelAmber
    }
    val infiniteTransition = rememberInfiniteTransition(label = "shield_pulse")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier.size(116.dp)
    ) {
        Canvas(modifier = Modifier.size(116.dp)) {
            val strokePx = 10.dp.toPx()
            val arcDiameter = size.minDimension - strokePx
            val topLeft = Offset(strokePx / 2f, strokePx / 2f)

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accentColor.copy(alpha = 0.22f * pulse),
                        Color.Transparent
                    )
                ),
                radius = size.minDimension / 2f
            )

            drawArc(
                color = SentinelSurfaceHighest,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = topLeft,
                size = Size(arcDiameter, arcDiameter),
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )

            drawArc(
                color = accentColor,
                startAngle = 135f,
                sweepAngle = 270f * (score.coerceIn(0, 100) / 100f),
                useCenter = false,
                topLeft = topLeft,
                size = Size(arcDiameter, arcDiameter),
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = if (isAlarmActive) Icons.Filled.NotificationsActive else Icons.Filled.Shield,
                contentDescription = "Security readiness shield",
                tint = accentColor,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "$score%",
                style = MaterialTheme.typography.titleLarge,
                color = SentinelTextPrimary,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
fun SecurityEventCard(
    event: SecurityEventEntity,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val severity = runCatching { EventSeverity.valueOf(event.severity) }.getOrDefault(EventSeverity.INFO)
    val eventType = runCatching { SecurityEventType.valueOf(event.eventType) }.getOrNull()

    val (accent, container) = when (severity) {
        EventSeverity.CRITICAL -> SentinelCrimson to SentinelCrimsonContainer
        EventSeverity.WARNING -> SentinelAmber to SentinelAmberContainer
        EventSeverity.VERIFIED -> SentinelEmerald to SentinelEmeraldContainer
        EventSeverity.INFO -> SentinelCyan to SentinelCyanContainer
    }

    val icon: ImageVector = when (eventType) {
        SecurityEventType.INTRUDER_PHOTO_CAPTURED,
        SecurityEventType.CAMERA_BLOCKED,
        SecurityEventType.DIAGNOSTIC_TEST -> Icons.Filled.CameraAlt
        SecurityEventType.EMAIL_SENT,
        SecurityEventType.EMAIL_FAILED,
        SecurityEventType.GMAIL_CONNECTED,
        SecurityEventType.GMAIL_DISCONNECTED -> Icons.Filled.Email
        SecurityEventType.ALARM_TRIGGERED,
        SecurityEventType.ALARM_DISARMED -> Icons.Filled.NotificationsActive
        SecurityEventType.DEVICE_ADMIN_ENABLED,
        SecurityEventType.PIN_UPDATED -> Icons.Filled.GppGood
        else -> Icons.Filled.Warning
    }

    val formattedTime = remember(event.timestampMillis) {
        SimpleDateFormat("MMM dd, yyyy • HH:mm:ss", Locale.getDefault())
            .format(Date(event.timestampMillis))
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = SentinelSurface),
        border = BorderStroke(1.dp, SentinelOutline.copy(alpha = 0.65f)),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .fillMaxWidth()
            .testTag("security_event_card_${event.id}")
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(14.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(container)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = event.title,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = event.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = SentinelTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (!event.photoPath.isNullOrBlank()) {
                        Spacer(modifier = Modifier.width(6.dp))
                        StatusPill(
                            label = "PHOTO",
                            color = SentinelCyan,
                            containerColor = SentinelCyanContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = event.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SentinelTextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (!event.locationSummary.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.LocationOn,
                            contentDescription = "Incident location",
                            tint = SentinelCyan,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = event.locationSummary,
                            style = MaterialTheme.typography.labelSmall,
                            color = SentinelCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                Spacer(modifier = Modifier.height(5.dp))
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelSmall,
                    color = SentinelTextMuted
                )
            }
        }
    }
}

@Composable
fun EventDetailDialog(
    event: SecurityEventEntity,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val formattedTime = remember(event.timestampMillis) {
        SimpleDateFormat("EEE, MMM dd yyyy • HH:mm:ss z", Locale.getDefault())
            .format(Date(event.timestampMillis))
    }
    val photoFile = remember(event.photoPath) {
        event.photoPath?.let { File(it) }?.takeIf { it.exists() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelSurfaceElevated,
        title = {
            Text(
                text = event.title,
                style = MaterialTheme.typography.titleLarge,
                color = SentinelTextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = formattedTime,
                    style = MaterialTheme.typography.labelMedium,
                    color = SentinelCyan
                )
                Text(
                    text = event.description,
                    style = MaterialTheme.typography.bodyLarge,
                    color = SentinelTextSecondary
                )
                if (!event.locationSummary.isNullOrBlank()) {
                    Text(
                        text = "Location: ${event.locationSummary}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelCyan
                    )
                }
                if (!event.emailRecipient.isNullOrBlank()) {
                    Text(
                        text = "Recipient: ${event.emailRecipient}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelTextMuted
                    )
                }
                if (photoFile != null) {
                    AsyncImage(
                        model = photoFile,
                        contentDescription = "Captured intruder front camera photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp)
                            .clip(MaterialTheme.shapes.medium)
                    )
                }
                OutlinedButton(
                    onClick = {
                        val locationLine = event.locationSummary?.let { "\nLocation: $it" }.orEmpty()
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            putExtra(Intent.EXTRA_SUBJECT, "[SENTINEL] ${event.title}")
                            putExtra(
                                Intent.EXTRA_TEXT,
                                "${event.title}\nTime: $formattedTime$locationLine\nDetails: ${event.description}"
                            )
                            if (photoFile != null) {
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "com.sentinel.antitheft.fileprovider",
                                    photoFile
                                )
                                type = "image/jpeg"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            } else {
                                type = "text/plain"
                            }
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Export Security Evidence"))
                    },
                    border = BorderStroke(1.dp, SentinelCyan.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("event_dialog_share_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Share,
                        contentDescription = null,
                        tint = SentinelCyan,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export / Share Incident", color = SentinelCyan)
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("event_dialog_close_button")
            ) {
                Text("Close", color = SentinelCyan)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDelete,
                modifier = Modifier.testTag("event_dialog_delete_button")
            ) {
                Text("Delete Log", color = SentinelCrimson)
            }
        }
    )
}

@Composable
fun NumericPinPad(
    pinValue: String,
    maxLength: Int = 6,
    onDigitPress: (String) -> Unit,
    onBackspace: () -> Unit,
    onSubmit: () -> Unit,
    submitLabel: String = "VERIFY",
    accentColor: Color = SentinelCyan,
    enabled: Boolean = true
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 12.dp)
        ) {
            repeat(maxLength) { index ->
                val filled = index < pinValue.length
                Box(
                    modifier = Modifier
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(if (filled) accentColor else SentinelSurfaceHighest)
                )
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        val rows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9")
        )

        rows.forEach { row ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.padding(vertical = 6.dp)
            ) {
                row.forEach { digit ->
                    PinKeyButton(
                        label = digit,
                        enabled = enabled && pinValue.length < maxLength,
                        onClick = { onDigitPress(digit) },
                        testTag = "pin_key_$digit"
                    )
                }
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(vertical = 6.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(SentinelSurfaceElevated)
                    .clickable(enabled = enabled && pinValue.isNotEmpty(), onClick = onBackspace)
                    .testTag("pin_key_backspace")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Backspace,
                    contentDescription = "Backspace",
                    tint = SentinelTextPrimary
                )
            }

            PinKeyButton(
                label = "0",
                enabled = enabled && pinValue.length < maxLength,
                onClick = { onDigitPress("0") },
                testTag = "pin_key_0"
            )

            Button(
                onClick = onSubmit,
                enabled = enabled && pinValue.length >= 4,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = accentColor,
                    contentColor = Color(0xFF070B12)
                ),
                modifier = Modifier
                    .size(68.dp)
                    .testTag("pin_key_submit")
            ) {
                Text(
                    text = "OK",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun PinKeyButton(
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = SentinelSurfaceElevated,
        shape = CircleShape,
        border = BorderStroke(1.dp, SentinelOutline),
        modifier = Modifier
            .size(68.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .testTag(testTag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.headlineMedium,
                color = SentinelTextPrimary
            )
        }
    }
}

@Composable
fun PinVerificationDialog(
    title: String,
    subtitle: String,
    onVerify: suspend (String) -> Pair<Boolean, Long>,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var cooldownSeconds by remember { mutableIntStateOf(0) }
    var triggerCheck by remember { mutableStateOf(false) }

    LaunchedEffect(cooldownSeconds) {
        if (cooldownSeconds > 0) {
            delay(1000)
            cooldownSeconds -= 1
        }
    }

    if (triggerCheck) {
        LaunchedEffect(pin) {
            val (valid, remainingCooldown) = onVerify(pin)
            triggerCheck = false
            if (valid) {
                onSuccess()
            } else {
                pin = ""
                if (remainingCooldown > 0L) {
                    cooldownSeconds = remainingCooldown.toInt()
                    errorMsg = "Too many wrong PIN attempts. Wait ${remainingCooldown}s."
                } else {
                    errorMsg = "Incorrect PIN. Try again."
                }
            }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelSurfaceElevated,
        title = {
            Text(text = title, style = MaterialTheme.typography.titleLarge, color = SentinelTextPrimary)
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SentinelTextSecondary
                )
                if (cooldownSeconds > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "LOCKED OUT: ${cooldownSeconds}s",
                        style = MaterialTheme.typography.labelLarge,
                        color = SentinelCrimson
                    )
                } else if (errorMsg != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorMsg!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelCrimson
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                NumericPinPad(
                    pinValue = pin,
                    onDigitPress = {
                        if (cooldownSeconds == 0) {
                            errorMsg = null
                            if (pin.length < 6) pin += it
                        }
                    },
                    onBackspace = { if (pin.isNotEmpty()) pin = pin.dropLast(1) },
                    onSubmit = { triggerCheck = true },
                    enabled = cooldownSeconds == 0
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = SentinelTextSecondary)
            }
        }
    )
}

@Composable
fun AndroidLimitationsDialog(
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelSurfaceElevated,
        icon = {
            Icon(
                imageVector = Icons.Filled.Info,
                contentDescription = "Android OS restrictions",
                tint = SentinelCyan
            )
        },
        title = {
            Text(
                text = "Android OS Security Boundaries",
                style = MaterialTheme.typography.titleLarge,
                color = SentinelTextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LimitationItem(
                    title = "1. Find My Device",
                    body = "Google's remote tracking APIs are private to Google Play Services. SENTINEL links directly to Google's official Find My Device app and web portal."
                )
                LimitationItem(
                    title = "2. Wrong Unlock Detection",
                    body = "DeviceAdminReceiver (watch-login) detects failed PIN, password, or pattern unlocks once enabled by you. Android does not broadcast failed biometric (fingerprint/face) attempts."
                )
                LimitationItem(
                    title = "3. Background Camera & GPS (Android 9–16)",
                    body = "Android restricts silent background camera and live background GPS fixes. SENTINEL elevates a lock-screen alert via Full-Screen Intent for foreground capture/GPS and falls back to last known location when backgrounded."
                )
                LimitationItem(
                    title = "4. Recent Apps vs Force Stop & OEM Battery",
                    body = "Swiping SENTINEL from Recent Apps does NOT stop the foreground Protection Service (START_STICKY) or WorkManager retries. However, choosing Force Stop in Android Settings halts all receivers until reopened, and some OEMs require setting Battery to Unrestricted / Autostart."
                )
                LimitationItem(
                    title = "5. Local Storage & Gmail OAuth 2.0",
                    body = "Secrets (PIN hash, OAuth tokens, emails) are AES-256-GCM encrypted in Android Keystore. Pending incidents & intruder JPEGs remain in app-private storage with automatic WorkManager retry when internet returns."
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.testTag("limitations_dialog_close")
            ) {
                Text("Understood")
            }
        }
    )
}

@Composable
private fun LimitationItem(title: String, body: String) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = SentinelCyan
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodyMedium,
            color = SentinelTextSecondary
        )
    }
}
