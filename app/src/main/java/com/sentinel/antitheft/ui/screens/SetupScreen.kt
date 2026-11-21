package com.sentinel.antitheft.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sentinel.antitheft.BuildConfig
import com.sentinel.antitheft.ui.components.StatusPill
import com.sentinel.antitheft.ui.theme.SentinelAmber
import com.sentinel.antitheft.ui.theme.SentinelAmberContainer
import com.sentinel.antitheft.ui.theme.SentinelCrimson
import com.sentinel.antitheft.ui.theme.SentinelCyan
import com.sentinel.antitheft.ui.theme.SentinelCyanContainer
import com.sentinel.antitheft.ui.theme.SentinelEmerald
import com.sentinel.antitheft.ui.theme.SentinelEmeraldContainer
import com.sentinel.antitheft.ui.theme.SentinelObsidian
import com.sentinel.antitheft.ui.theme.SentinelOutline
import com.sentinel.antitheft.ui.theme.SentinelSurface
import com.sentinel.antitheft.ui.theme.SentinelSurfaceElevated
import com.sentinel.antitheft.ui.theme.SentinelTextMuted
import com.sentinel.antitheft.ui.theme.SentinelTextPrimary
import com.sentinel.antitheft.ui.theme.SentinelTextSecondary
import com.sentinel.antitheft.ui.viewmodel.SentinelUiState
import com.sentinel.antitheft.ui.viewmodel.SentinelViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SetupScreen(
    uiState: SentinelUiState,
    viewModel: SentinelViewModel
) {
    val context = LocalContext.current
    val settings = uiState.settings
    val status = uiState.systemStatus

    var recipientInput by remember(settings.recipientEmailAddress) {
        mutableStateOf(settings.recipientEmailAddress)
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshSystemStatus()
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        viewModel.refreshSystemStatus()
    }

    val notificationsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        viewModel.refreshSystemStatus()
        viewModel.syncBackgroundProtectionService()
    }

    val deviceAdminLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshSystemStatus()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.refreshSystemStatus()
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxSize()
            .background(SentinelObsidian)
    ) {
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .testTag("setup_screen")
        ) {
            item {
                Column {
                    Text(
                        text = "Permissions & Gmail Setup",
                        style = MaterialTheme.typography.headlineMedium,
                        color = SentinelTextPrimary
                    )
                    Text(
                        text = "Configure Android security privileges, explicit owner consent, and Gmail OAuth 2.0.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SentinelTextSecondary
                    )
                }
            }

            // Permissions Checklist
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                    border = BorderStroke(1.dp, SentinelOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Text(
                            text = "REQUIRED ANDROID PERMISSIONS",
                            style = MaterialTheme.typography.labelLarge,
                            color = SentinelCyan
                        )

                        PermissionRow(
                            icon = Icons.Filled.AdminPanelSettings,
                            title = "Device Administrator (watch-login)",
                            description = when {
                                status.isDeviceAdminActive && !status.isWatchLoginPolicyGranted ->
                                    "Admin enabled, but watch-login policy is not granted. Deactivate and re-enable Device Admin."
                                else ->
                                    "Detects submitted failed lock-screen PIN (4+ digits), pattern (4+ dots), or password attempts. Android does not report fingerprint/face failures."
                            },
                            isGranted = status.isDeviceAdminActive && status.isWatchLoginPolicyGranted,
                            actionLabel = when {
                                status.isDeviceAdminActive && status.isWatchLoginPolicyGranted -> "Active"
                                status.isDeviceAdminActive -> "Re-enable"
                                else -> "Enable"
                            },
                            testTag = "grant_device_admin_button",
                            onAction = {
                                deviceAdminLauncher.launch(viewModel.buildDeviceAdminIntent())
                            }
                        )

                        Text(
                            text = "Diagnostic: ${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) • watch-login=${if (status.isWatchLoginPolicyGranted) "ACTIVE" else "INACTIVE"}",
                            style = MaterialTheme.typography.labelMedium,
                            color = SentinelTextMuted
                        )

                        PermissionRow(
                            icon = Icons.Filled.Notifications,
                            title = "Security & Alarm Notifications",
                            description = "Required for the Background Protection Service, audible fallback alarm alerts, and lock-screen disarm controls.",
                            isGranted = status.isNotificationsGranted,
                            actionLabel = if (status.isNotificationsGranted) "Enabled" else "Enable",
                            testTag = "grant_notifications_button",
                            onAction = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !status.isNotificationsGranted) {
                                    notificationsPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    viewModel.openNotificationSettings(context)
                                }
                            }
                        )

                        PermissionRow(
                            icon = Icons.Filled.BatteryChargingFull,
                            title = "Unrestricted Battery / Background",
                            description = "Set SENTINEL to Unrestricted so Android and OEM power managers (Samsung, Xiaomi, Oppo, Vivo, OnePlus) do not kill background protection after leaving Recent Apps.",
                            isGranted = status.isBatteryOptimizationIgnored,
                            actionLabel = if (status.isBatteryOptimizationIgnored) "Unrestricted" else "Settings",
                            testTag = "grant_battery_optimization_button",
                            onAction = {
                                viewModel.openBatteryOptimizationSettings(context)
                            }
                        )

                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            PermissionRow(
                                icon = Icons.Filled.Fullscreen,
                                title = "Full-Screen Alarm Notification",
                                description = "Allows SENTINEL to surface the PIN disarm & foreground camera window over the lock screen.",
                                isGranted = status.isFullScreenIntentAllowed,
                                actionLabel = if (status.isFullScreenIntentAllowed) "Allowed" else "Settings",
                                testTag = "grant_fullscreen_button",
                                onAction = {
                                    viewModel.openFullScreenIntentSettings(context)
                                }
                            )
                        }

                        PermissionRow(
                            icon = Icons.Filled.CameraAlt,
                            title = "Front Camera Access",
                            description = "Captures intruder photo only when a foreground security window is permitted by Android.",
                            isGranted = status.isCameraGranted,
                            actionLabel = if (status.isCameraGranted) "Granted" else "Grant",
                            testTag = "grant_camera_button",
                            onAction = {
                                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        )

                        PermissionRow(
                            icon = Icons.Filled.LocationOn,
                            title = "Incident GPS Location",
                            description = "Reads device coordinates via Fused Location Provider for Gmail alerts (foreground-only; falls back to cached fix if backgrounded).",
                            isGranted = status.isLocationGranted,
                            actionLabel = if (status.isLocationGranted) "Granted" else "Grant",
                            testTag = "grant_location_button",
                            onAction = {
                                locationPermissionLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            }
                        )
                    }
                }
            }

            // Explicit Owner Privacy Consents
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                    border = BorderStroke(1.dp, SentinelOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.PrivacyTip,
                                contentDescription = "Owner privacy consent",
                                tint = SentinelCyan
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "EXPLICIT OWNER CONSENT",
                                style = MaterialTheme.typography.labelLarge,
                                color = SentinelCyan
                            )
                        }
                        Text(
                            text = "SENTINEL stores all logs locally with zero central servers and will never capture photos, read GPS coordinates, or send emails without your explicit authorization below.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SentinelTextSecondary
                        )

                        ConsentSwitchRow(
                            title = "Authorize Intruder Photo Capture",
                            subtitle = "Save front-camera JPEG locally in app-private storage after failed unlock threshold.",
                            checked = settings.consentCameraCapture,
                            testTag = "consent_camera_switch",
                            onCheckedChange = { viewModel.setCameraConsent(it) }
                        )

                        ConsentSwitchRow(
                            title = "Authorize Incident GPS Location",
                            subtitle = "Attach latitude, longitude, accuracy, timestamp, and Google Maps link to incident logs & alerts.",
                            checked = settings.consentLocationReporting,
                            testTag = "consent_location_switch",
                            onCheckedChange = { viewModel.setLocationConsent(it) }
                        )

                        ConsentSwitchRow(
                            title = "Authorize Gmail Alert Dispatch",
                            subtitle = "Send timestamped incident report, location, & authorized photo to your Gmail via OAuth 2.0.",
                            checked = settings.consentEmailDispatch,
                            testTag = "consent_email_switch",
                            onCheckedChange = { viewModel.setEmailConsent(it) }
                        )
                    }
                }
            }

            // Gmail OAuth 2.0 Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                    border = BorderStroke(1.dp, SentinelOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.Email,
                                    contentDescription = "Gmail OAuth 2.0",
                                    tint = SentinelCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Gmail OAuth 2.0",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = SentinelTextPrimary
                                )
                            }
                            StatusPill(
                                label = when {
                                    settings.hasOAuthToken -> "CONNECTED"
                                    uiState.isOAuthClientIdConfigured -> "READY TO LINK"
                                    else -> "PREPARED (NO CLIENT ID)"
                                },
                                color = when {
                                    settings.hasOAuthToken -> SentinelEmerald
                                    uiState.isOAuthClientIdConfigured -> SentinelCyan
                                    else -> SentinelAmber
                                },
                                containerColor = when {
                                    settings.hasOAuthToken -> SentinelEmeraldContainer
                                    uiState.isOAuthClientIdConfigured -> SentinelCyanContainer
                                    else -> SentinelAmberContainer
                                }
                            )
                        }

                        if (!uiState.isOAuthClientIdConfigured) {
                            Card(
                                colors = CardDefaults.cardColors(containerColor = SentinelSurfaceElevated),
                                border = BorderStroke(1.dp, SentinelAmber.copy(alpha = 0.5f))
                            ) {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                    modifier = Modifier.padding(12.dp)
                                ) {
                                    Text(
                                        text = "Prepared for Later OAuth Configuration",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = SentinelAmber
                                    )
                                    Text(
                                        text = "All local security features (Device Admin, Front Camera, GPS Location, Alarm, PIN, and Activity Log) work without Gmail credentials. To enable automated Gmail alerts later, add an Android OAuth 2.0 Client ID to GMAIL_OAUTH_CLIENT_ID in AI Studio Secrets:",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SentinelTextSecondary
                                    )
                                    Text(
                                        text = "• Client Type: Android (enable custom URI scheme)\n• Package: com.sentinel.antitheft\n• Redirect URI: com.sentinel.antitheft:/oauth2redirect",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SentinelCyan
                                    )
                                }
                            }
                        }

                        if (settings.hasOAuthToken && !settings.connectedGmailAddress.isNullOrBlank()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = "Verified account",
                                    tint = SentinelEmerald,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Authorized Account: ${settings.connectedGmailAddress}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SentinelEmerald
                                )
                            }
                        } else {
                            Text(
                                text = "Uses RFC 8252 OAuth 2.0 PKCE via Google Sign-In. Tokens are encrypted with Android Keystore AES-256-GCM; Gmail passwords are never requested or stored.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SentinelTextSecondary
                            )
                        }

                        // Delivery status & Room/WorkManager queue summary
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(SentinelSurfaceElevated, MaterialTheme.shapes.small)
                                .padding(10.dp)
                        ) {
                            val lastSentFormatted = remember(settings.lastEmailSentAtMillis) {
                                settings.lastEmailSentAtMillis?.let {
                                    SimpleDateFormat("MMM dd, HH:mm:ss", Locale.getDefault()).format(Date(it))
                                }
                            }
                            Text(
                                text = "Last Email Status: ${settings.lastEmailDeliveryStatus}" +
                                    if (lastSentFormatted != null) " ($lastSentFormatted)" else "",
                                style = MaterialTheme.typography.labelMedium,
                                color = SentinelTextPrimary
                            )
                            Text(
                                text = if (uiState.pendingEmailCount > 0) {
                                    "${uiState.pendingEmailCount} incident email(s) persisted in Room and queued for WorkManager retry when online."
                                } else {
                                    "Offline retry queue: 0 pending incidents."
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.pendingEmailCount > 0) SentinelCyan else SentinelTextMuted
                            )
                        }

                        OutlinedTextField(
                            value = recipientInput,
                            onValueChange = { recipientInput = it },
                            label = { Text("Alert Recipient Gmail") },
                            placeholder = { Text("owner@gmail.com") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SentinelCyan,
                                unfocusedBorderColor = SentinelOutline,
                                focusedTextColor = SentinelTextPrimary,
                                unfocusedTextColor = SentinelTextPrimary,
                                focusedLabelColor = SentinelCyan,
                                unfocusedLabelColor = SentinelTextSecondary
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("recipient_email_input")
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { viewModel.startGmailOAuthFlow(context) },
                                enabled = !uiState.isOAuthInProgress && uiState.isOAuthClientIdConfigured,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SentinelCyan,
                                    contentColor = SentinelObsidian
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("connect_gmail_oauth_button")
                            ) {
                                if (uiState.isOAuthInProgress) {
                                    CircularProgressIndicator(
                                        color = SentinelObsidian,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(18.dp)
                                    )
                                } else {
                                    Text(
                                        text = when {
                                            !uiState.isOAuthClientIdConfigured -> "Awaiting Client ID"
                                            settings.hasOAuthToken -> "Reconnect OAuth"
                                            else -> "Connect Gmail"
                                        },
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }

                            OutlinedButton(
                                onClick = { viewModel.updateRecipientEmail(recipientInput) },
                                border = BorderStroke(1.dp, SentinelOutline),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("save_recipient_email_button")
                            ) {
                                Text("Save Email", color = SentinelTextPrimary)
                            }
                        }

                        if (settings.hasOAuthToken) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                OutlinedButton(
                                    onClick = { viewModel.sendTestSecurityEmail() },
                                    border = BorderStroke(1.dp, SentinelEmerald.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("send_test_email_button")
                                ) {
                                    Text("Send Test Email", color = SentinelEmerald)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.disconnectGmailOAuth() },
                                    border = BorderStroke(1.dp, SentinelCrimson.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .weight(1f)
                                        .minimumInteractiveComponentSize()
                                        .testTag("disconnect_gmail_button")
                                ) {
                                    Text("Revoke Tokens", color = SentinelCrimson)
                                }
                            }
                            if (uiState.pendingEmailCount > 0) {
                                OutlinedButton(
                                    onClick = { viewModel.retryPendingEmails() },
                                    border = BorderStroke(1.dp, SentinelCyan.copy(alpha = 0.6f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .minimumInteractiveComponentSize()
                                        .testTag("retry_pending_emails_button")
                                ) {
                                    Text("Retry ${uiState.pendingEmailCount} Queued Email(s) Now", color = SentinelCyan)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    icon: ImageVector,
    title: String,
    description: String,
    isGranted: Boolean,
    actionLabel: String,
    testTag: String,
    onAction: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = if (isGranted) SentinelEmerald else SentinelAmber,
            modifier = Modifier.size(24.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = SentinelTextPrimary
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium,
                color = SentinelTextMuted
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        OutlinedButton(
            onClick = onAction,
            border = BorderStroke(
                1.dp,
                if (isGranted) SentinelEmerald.copy(alpha = 0.5f) else SentinelCyan
            ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag)
        ) {
            Text(
                text = actionLabel,
                color = if (isGranted) SentinelEmerald else SentinelCyan,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
private fun ConsentSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .background(SentinelSurfaceElevated, MaterialTheme.shapes.small)
            .padding(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = SentinelTextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = SentinelTextSecondary
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = SentinelObsidian,
                checkedTrackColor = SentinelEmerald
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}
