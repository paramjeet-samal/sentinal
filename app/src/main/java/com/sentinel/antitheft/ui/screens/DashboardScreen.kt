package com.sentinel.antitheft.ui.screens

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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.GppGood
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.LocationSearching
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.sentinel.antitheft.data.SecurityEventEntity
import com.sentinel.antitheft.ui.components.AndroidLimitationsDialog
import com.sentinel.antitheft.ui.components.EventDetailDialog
import com.sentinel.antitheft.ui.components.PinVerificationDialog
import com.sentinel.antitheft.ui.components.SecurityEventCard
import com.sentinel.antitheft.ui.components.SentinelReadinessRing
import com.sentinel.antitheft.ui.components.StatusPill
import com.sentinel.antitheft.ui.theme.SentinelAmber
import com.sentinel.antitheft.ui.theme.SentinelAmberContainer
import com.sentinel.antitheft.ui.theme.SentinelCrimson
import com.sentinel.antitheft.ui.theme.SentinelCrimsonContainer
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

@Composable
fun DashboardScreen(
    uiState: SentinelUiState,
    recentEvents: List<SecurityEventEntity>,
    viewModel: SentinelViewModel,
    onNavigateToSetup: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToLog: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showLimitationsDialog by remember { mutableStateOf(false) }
    var showDisarmPinDialog by remember { mutableStateOf(false) }
    var selectedEvent by remember { mutableStateOf<SecurityEventEntity?>(null) }

    val settings = uiState.settings
    val status = uiState.systemStatus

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
                .testTag("dashboard_screen")
        ) {
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Text(
                            text = "SENTINEL",
                            style = MaterialTheme.typography.headlineLarge,
                            color = SentinelTextPrimary
                        )
                        Text(
                            text = "SECURITY COMMAND DASHBOARD",
                            style = MaterialTheme.typography.labelSmall,
                            color = SentinelCyan
                        )
                    }
                    IconButton(
                        onClick = { showLimitationsDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("open_limitations_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Info,
                            contentDescription = "Android security boundaries",
                            tint = SentinelCyan
                        )
                    }
                }
            }

            if (settings.isAlarmActive) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SentinelCrimsonContainer),
                        border = BorderStroke(1.5.dp, SentinelCrimson),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.NotificationsActive,
                                    contentDescription = "Active alarm",
                                    tint = SentinelCrimson
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = "ANTI-THEFT ALARM SOUNDING",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SentinelCrimson,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Text(
                                text = "Verify your App Security PIN to silence the siren and reset the lockout streak.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SentinelTextPrimary
                            )
                            Button(
                                onClick = { showDisarmPinDialog = true },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SentinelCrimson,
                                    contentColor = SentinelTextPrimary
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .minimumInteractiveComponentSize()
                                    .testTag("dashboard_disarm_alarm_button")
                            ) {
                                Text("ENTER PIN TO DISARM ALARM", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Hero Security Readiness Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                    border = BorderStroke(1.dp, SentinelOutline),
                    shape = MaterialTheme.shapes.large,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(SentinelSurfaceElevated, SentinelSurface)
                                )
                            )
                            .padding(18.dp)
                    ) {
                        SentinelReadinessRing(
                            score = uiState.readinessScore,
                            isAlarmActive = settings.isAlarmActive
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            val badge = when {
                                settings.isAlarmActive -> Triple("ALARM ACTIVE", SentinelCrimson, SentinelCrimsonContainer)
                                uiState.readinessScore >= 80 && status.isDeviceAdminActive ->
                                    Triple("ARMED & READY", SentinelEmerald, SentinelEmeraldContainer)
                                uiState.readinessScore >= 40 ->
                                    Triple("PARTIAL SHIELD", SentinelAmber, SentinelAmberContainer)
                                else -> Triple("SETUP REQUIRED", SentinelCrimson, SentinelCrimsonContainer)
                            }
                            StatusPill(label = badge.first, color = badge.second, containerColor = badge.third)
                            Text(
                                text = if (status.isDeviceAdminActive) {
                                    "Watch-login monitor active. Threshold: ${settings.failedAttemptThreshold} failed attempt(s)."
                                } else {
                                    "Activate Device Admin & permissions in Setup to monitor wrong unlocks."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = SentinelTextSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = onNavigateToSetup,
                                    border = BorderStroke(1.dp, SentinelCyan.copy(alpha = 0.6f)),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("hero_setup_button")
                                ) {
                                    Text("Configure", color = SentinelCyan, style = MaterialTheme.typography.labelLarge)
                                }
                                OutlinedButton(
                                    onClick = onNavigateToSettings,
                                    border = BorderStroke(1.dp, SentinelOutline),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("hero_settings_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Tune,
                                        contentDescription = null,
                                        tint = SentinelTextPrimary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("PIN & Siren", color = SentinelTextPrimary, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }
                }
            }

            // Background Protection Service Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                    border = BorderStroke(1.dp, SentinelOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Shield,
                                    contentDescription = "Background protection service",
                                    tint = if (uiState.isProtectionServiceRunning) SentinelEmerald else SentinelAmber
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Background Protection",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = SentinelTextPrimary
                                    )
                                    Text(
                                        text = when {
                                            uiState.isProtectionServiceRunning ->
                                                "Foreground monitor active • survives Recent Apps removal"
                                            !status.isNotificationsGranted ->
                                                "Notification permission required to run monitor"
                                            settings.isBackgroundProtectionEnabled ->
                                                "Standby • starting on resume"
                                            else ->
                                                "Paused by owner"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (uiState.isProtectionServiceRunning) SentinelEmerald else SentinelAmber
                                    )
                                }
                            }
                            Switch(
                                checked = settings.isBackgroundProtectionEnabled,
                                onCheckedChange = { viewModel.toggleBackgroundProtection(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SentinelObsidian,
                                    checkedTrackColor = SentinelEmerald
                                ),
                                modifier = Modifier.testTag("toggle_background_protection")
                            )
                        }
                        Text(
                            text = "Runs a low-distraction Android foreground service (specialUse) and persists pending alerts in Room + WorkManager so protection continues after swiping SENTINEL from Recent Apps. Note: Force Stop in Android Settings halts all apps until reopened.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SentinelTextSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            StatusPill(
                                label = if (status.isBatteryOptimizationIgnored) "BATTERY UNRESTRICTED" else "BATTERY OPTIMIZED",
                                color = if (status.isBatteryOptimizationIgnored) SentinelEmerald else SentinelAmber,
                                containerColor = if (status.isBatteryOptimizationIgnored) SentinelEmeraldContainer else SentinelAmberContainer
                            )
                            if (uiState.pendingEmailCount > 0) {
                                StatusPill(
                                    label = "${uiState.pendingEmailCount} EMAIL QUEUED",
                                    color = SentinelCyan,
                                    containerColor = SentinelCyanContainer
                                )
                            }
                        }
                    }
                }
            }

            // Feature 1: Find My Device & Real Incident GPS Reporting
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                    border = BorderStroke(1.dp, SentinelOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.LocationSearching,
                                    contentDescription = "Find My Device and GPS",
                                    tint = SentinelCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Location & Find My Device",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = SentinelTextPrimary
                                )
                            }
                            StatusPill(
                                label = when {
                                    status.isLocationGranted &&
                                        settings.consentLocationReporting &&
                                        status.findMyDeviceReadiness.isDeviceLocationEnabled -> "GPS READY"
                                    status.findMyDeviceReadiness.isDeviceLocationEnabled -> "CONSENT NEEDED"
                                    else -> "GPS OFF"
                                },
                                color = if (status.isLocationGranted &&
                                    settings.consentLocationReporting &&
                                    status.findMyDeviceReadiness.isDeviceLocationEnabled
                                ) SentinelEmerald else SentinelAmber,
                                containerColor = if (status.isLocationGranted &&
                                    settings.consentLocationReporting &&
                                    status.findMyDeviceReadiness.isDeviceLocationEnabled
                                ) SentinelEmeraldContainer else SentinelAmberContainer
                            )
                        }
                        Text(
                            text = "Fused Location Provider attaches live or last-known coordinates + Google Maps link to incident logs & Gmail alerts. Google's remote tracking APIs are private to Play Services; use official Find My Device below to track remotely.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SentinelTextSecondary
                        )
                        if (!uiState.lastDiagnosticLocationText.isNullOrBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(SentinelSurfaceElevated, MaterialTheme.shapes.small)
                                    .padding(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = "Last verified GPS fix",
                                    tint = SentinelCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = uiState.lastDiagnosticLocationText,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SentinelTextPrimary
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = { viewModel.runLocationDiagnosticTest() },
                            enabled = !uiState.isLocationDiagnosticRunning,
                            border = BorderStroke(1.dp, SentinelCyan.copy(alpha = 0.55f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("test_location_fix_button")
                        ) {
                            if (uiState.isLocationDiagnosticRunning) {
                                CircularProgressIndicator(
                                    color = SentinelCyan,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(16.dp)
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.LocationOn,
                                    contentDescription = null,
                                    tint = SentinelCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Test Fused GPS Location Fix", color = SentinelCyan)
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Button(
                                onClick = { viewModel.launchFindMyDeviceApp(context) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = SentinelCyan,
                                    contentColor = SentinelObsidian
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("launch_fmd_app_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (status.findMyDeviceReadiness.isOfficialAppInstalled) "Open FMD App" else "Get FMD App",
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            OutlinedButton(
                                onClick = { viewModel.launchFindMyDeviceWeb(context) },
                                border = BorderStroke(1.dp, SentinelOutline),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("launch_fmd_web_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Public,
                                    contentDescription = null,
                                    tint = SentinelTextPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("FMD Web Portal", color = SentinelTextPrimary)
                            }
                        }
                    }
                }
            }

            // Feature 2: Wrong Password Detection & Intruder Photo
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                    border = BorderStroke(1.dp, SentinelOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CameraAlt,
                                    contentDescription = "Intruder photo capture",
                                    tint = SentinelCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Intruder Photo & Gmail Alert",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = SentinelTextPrimary
                                    )
                                    Text(
                                        text = if (settings.hasOAuthToken) {
                                            "OAuth: ${settings.connectedGmailAddress} • ${settings.lastEmailDeliveryStatus}"
                                        } else {
                                            "Gmail OAuth not connected"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (settings.hasOAuthToken) SentinelEmerald else SentinelAmber
                                    )
                                }
                            }
                            Switch(
                                checked = settings.isIntruderCaptureEnabled,
                                onCheckedChange = { viewModel.toggleIntruderCapture(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SentinelObsidian,
                                    checkedTrackColor = SentinelCyan
                                ),
                                modifier = Modifier.testTag("toggle_intruder_capture")
                            )
                        }
                        Text(
                            text = "Requires Device Admin, explicit Camera & Email consents, and foreground alert elevation (Android 9+ restricts silent background camera access).",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SentinelTextSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.runDiagnosticCameraTest(lifecycleOwner) },
                                enabled = !uiState.isDiagnosticRunning,
                                border = BorderStroke(1.dp, SentinelCyan.copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("test_camera_capture_button")
                            ) {
                                if (uiState.isDiagnosticRunning) {
                                    CircularProgressIndicator(
                                        color = SentinelCyan,
                                        strokeWidth = 2.dp,
                                        modifier = Modifier.size(16.dp)
                                    )
                                } else {
                                    Text("Test Front Camera", color = SentinelCyan)
                                }
                            }
                            OutlinedButton(
                                onClick = onNavigateToSetup,
                                border = BorderStroke(1.dp, SentinelOutline),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("goto_setup_from_intruder_button")
                            ) {
                                Text("Permissions & Gmail", color = SentinelTextPrimary)
                            }
                        }
                    }
                }
            }

            // Feature 3: Anti-Theft Alarm
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                    border = BorderStroke(1.dp, SentinelOutline),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.GppGood,
                                    contentDescription = "Anti-Theft Alarm",
                                    tint = SentinelCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = "Anti-Theft Siren Alarm",
                                        style = MaterialTheme.typography.titleLarge,
                                        color = SentinelTextPrimary
                                    )
                                    Text(
                                        text = "${settings.alarmSoundPreset.label} • ${(settings.alarmVolumeFraction * 100).toInt()}% Vol",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = SentinelTextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = settings.isAlarmEnabled,
                                onCheckedChange = { viewModel.toggleAlarmEnabled(it) },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SentinelObsidian,
                                    checkedTrackColor = SentinelCyan
                                ),
                                modifier = Modifier.testTag("toggle_alarm_enabled")
                            )
                        }
                        Text(
                            text = "Plays continuously over the Android Alarm audio stream until your verified App Security PIN is entered.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SentinelTextSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            OutlinedButton(
                                onClick = { viewModel.triggerOwnerAlarmTest() },
                                border = BorderStroke(1.dp, SentinelAmber.copy(alpha = 0.65f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("test_alarm_button")
                            ) {
                                Text("Trigger Alarm Test", color = SentinelAmber)
                            }
                            OutlinedButton(
                                onClick = onNavigateToSettings,
                                border = BorderStroke(1.dp, SentinelOutline),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("configure_alarm_button")
                            ) {
                                Text("Configure PIN", color = SentinelTextPrimary)
                            }
                        }
                    }
                }
            }

            // Recent Activity Header
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Text(
                        text = "RECENT TELEMETRY",
                        style = MaterialTheme.typography.labelLarge,
                        color = SentinelTextSecondary
                    )
                    TextButton(
                        onClick = onNavigateToLog,
                        modifier = Modifier.testTag("view_all_logs_button")
                    ) {
                        Text("View Full Log", color = SentinelCyan)
                    }
                }
            }

            if (recentEvents.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                        border = BorderStroke(1.dp, SentinelOutline.copy(alpha = 0.5f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp)
                        ) {
                            Text(
                                text = "No security incidents recorded yet.",
                                style = MaterialTheme.typography.titleMedium,
                                color = SentinelTextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Failed unlock detections, GPS coordinates, intruder captures, and OAuth dispatches appear here.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SentinelTextMuted
                            )
                        }
                    }
                }
            } else {
                items(recentEvents, key = { it.id }) { event ->
                    SecurityEventCard(
                        event = event,
                        onClick = { selectedEvent = event }
                    )
                }
            }
        }
    }

    if (showLimitationsDialog) {
        AndroidLimitationsDialog(onDismiss = { showLimitationsDialog = false })
    }

    if (showDisarmPinDialog) {
        PinVerificationDialog(
            title = "Disarm Anti-Theft Alarm",
            subtitle = "Enter your App Security PIN to stop the alarm.",
            onVerify = { pin -> viewModel.verifyAndDisarmAlarmWithLockout(pin) },
            onSuccess = {
                showDisarmPinDialog = false
            },
            onDismiss = { showDisarmPinDialog = false }
        )
    }

    selectedEvent?.let { event ->
        EventDetailDialog(
            event = event,
            onDismiss = { selectedEvent = null },
            onDelete = {
                viewModel.deleteEvent(event)
                selectedEvent = null
            }
        )
    }
}
