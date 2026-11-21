package com.sentinel.antitheft.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sentinel.antitheft.security.AlarmSoundPreset
import com.sentinel.antitheft.ui.components.NumericPinPad
import com.sentinel.antitheft.ui.components.PinVerificationDialog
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
import com.sentinel.antitheft.ui.theme.SentinelSurfaceHighest
import com.sentinel.antitheft.ui.theme.SentinelTextMuted
import com.sentinel.antitheft.ui.theme.SentinelTextPrimary
import com.sentinel.antitheft.ui.theme.SentinelTextSecondary
import com.sentinel.antitheft.ui.viewmodel.SentinelUiState
import com.sentinel.antitheft.ui.viewmodel.SentinelViewModel
import kotlin.math.roundToInt

@Composable
fun SecuritySettingsScreen(
    uiState: SentinelUiState,
    viewModel: SentinelViewModel
) {
    val settings = uiState.settings

    var showVerifyCurrentPinForChange by remember { mutableStateOf(false) }
    var showCreateNewPinDialog by remember { mutableStateOf(false) }
    var previewingPreset by remember { mutableStateOf<AlarmSoundPreset?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            viewModel.stopAlarmTonePreview()
        }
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
                .testTag("settings_screen")
        ) {
            item {
                Column {
                    Text(
                        text = "Security & Alarm Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        color = SentinelTextPrimary
                    )
                    Text(
                        text = "Configure your Keystore-protected Security PIN, trigger threshold, and alarm acoustics.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SentinelTextSecondary
                    )
                }
            }

            // App Security PIN Card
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
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "App Security PIN",
                                    tint = SentinelCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "App Security PIN",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = SentinelTextPrimary
                                )
                            }
                            StatusPill(
                                label = if (settings.isPinConfigured) "SET" else "UNSET",
                                color = if (settings.isPinConfigured) SentinelEmerald else SentinelAmber,
                                containerColor = if (settings.isPinConfigured) SentinelEmeraldContainer else SentinelAmberContainer
                            )
                        }
                        Text(
                            text = "Required to disarm an active anti-theft alarm and clear sensitive activity logs. Stored as a salted PBKDF2 hash wrapped by Android Keystore.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SentinelTextSecondary
                        )
                        Button(
                            onClick = {
                                if (settings.isPinConfigured) {
                                    showVerifyCurrentPinForChange = true
                                } else {
                                    showCreateNewPinDialog = true
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SentinelCyan,
                                contentColor = SentinelObsidian
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .testTag("configure_pin_button")
                        ) {
                            Text(
                                text = if (settings.isPinConfigured) "Change Security PIN" else "Create Security PIN",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            // Wrong Password Threshold Card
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
                        Text(
                            text = "FAILED UNLOCK THRESHOLD",
                            style = MaterialTheme.typography.labelLarge,
                            color = SentinelCyan
                        )
                        Text(
                            text = "Trigger alarm and intruder capture after consecutive wrong device PIN/password entries:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SentinelTextSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf(1, 2, 3, 5).forEach { count ->
                                val selected = settings.failedAttemptThreshold == count
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setFailedAttemptThreshold(count) },
                                    label = {
                                        Text(
                                            text = "$count ${if (count == 1) "try" else "tries"}",
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SentinelCyanContainer,
                                        selectedLabelColor = SentinelCyan
                                    ),
                                    modifier = Modifier.testTag("threshold_chip_$count")
                                )
                            }
                        }
                    }
                }
            }

            // Alarm Volume & Tactile Settings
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
                                    imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Alarm volume",
                                    tint = SentinelCyan
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Alarm Volume & Sound",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = SentinelTextPrimary
                                )
                            }
                            Text(
                                text = "${(settings.alarmVolumeFraction * 100).roundToInt()}%",
                                style = MaterialTheme.typography.labelLarge,
                                color = SentinelCyan
                            )
                        }

                        Slider(
                            value = settings.alarmVolumeFraction,
                            onValueChange = { newVol ->
                                viewModel.updateAlarmConfig(
                                    preset = settings.alarmSoundPreset,
                                    volumeFraction = newVol,
                                    vibrate = settings.vibrateOnAlarm,
                                    strobe = settings.strobeScreenOnAlarm
                                )
                            },
                            valueRange = 0.1f..1.0f,
                            colors = SliderDefaults.colors(
                                thumbColor = SentinelCyan,
                                activeTrackColor = SentinelCyan,
                                inactiveTrackColor = SentinelSurfaceHighest
                            ),
                            modifier = Modifier.testTag("alarm_volume_slider")
                        )

                        AlarmSoundPreset.entries.forEach { preset ->
                            val selected = settings.alarmSoundPreset == preset
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (selected) SentinelCyanContainer.copy(alpha = 0.45f)
                                        else SentinelSurfaceElevated,
                                        MaterialTheme.shapes.small
                                    )
                                    .clickable {
                                        viewModel.updateAlarmConfig(
                                            preset = preset,
                                            volumeFraction = settings.alarmVolumeFraction,
                                            vibrate = settings.vibrateOnAlarm,
                                            strobe = settings.strobeScreenOnAlarm
                                        )
                                    }
                                    .padding(horizontal = 8.dp, vertical = 6.dp)
                                    .testTag("alarm_preset_${preset.name}")
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = {
                                        viewModel.updateAlarmConfig(
                                            preset = preset,
                                            volumeFraction = settings.alarmVolumeFraction,
                                            vibrate = settings.vibrateOnAlarm,
                                            strobe = settings.strobeScreenOnAlarm
                                        )
                                    },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = SentinelCyan,
                                        unselectedColor = SentinelTextMuted
                                    )
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = preset.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = SentinelTextPrimary
                                    )
                                    Text(
                                        text = preset.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = SentinelTextSecondary
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (previewingPreset == preset) {
                                            viewModel.stopAlarmTonePreview()
                                            previewingPreset = null
                                        } else {
                                            previewingPreset = preset
                                            viewModel.previewAlarmTone(preset, settings.alarmVolumeFraction)
                                        }
                                    },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("preview_preset_${preset.name}")
                                ) {
                                    Icon(
                                        imageVector = if (previewingPreset == preset) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                                        contentDescription = "Preview ${preset.label}",
                                        tint = SentinelCyan
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Continuous Vibration", style = MaterialTheme.typography.titleMedium, color = SentinelTextPrimary)
                                Text("Pulse haptic motor alongside siren.", style = MaterialTheme.typography.bodyMedium, color = SentinelTextSecondary)
                            }
                            Switch(
                                checked = settings.vibrateOnAlarm,
                                onCheckedChange = {
                                    viewModel.updateAlarmConfig(
                                        preset = settings.alarmSoundPreset,
                                        volumeFraction = settings.alarmVolumeFraction,
                                        vibrate = it,
                                        strobe = settings.strobeScreenOnAlarm
                                    )
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SentinelObsidian,
                                    checkedTrackColor = SentinelCyan
                                ),
                                modifier = Modifier.testTag("vibrate_alarm_switch")
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Visual Lock-Screen Alert Strobe", style = MaterialTheme.typography.titleMedium, color = SentinelTextPrimary)
                                Text("Flash high-contrast crimson beacon on disarm screen.", style = MaterialTheme.typography.bodyMedium, color = SentinelTextSecondary)
                            }
                            Switch(
                                checked = settings.strobeScreenOnAlarm,
                                onCheckedChange = {
                                    viewModel.updateAlarmConfig(
                                        preset = settings.alarmSoundPreset,
                                        volumeFraction = settings.alarmVolumeFraction,
                                        vibrate = settings.vibrateOnAlarm,
                                        strobe = it
                                    )
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = SentinelObsidian,
                                    checkedTrackColor = SentinelCyan
                                ),
                                modifier = Modifier.testTag("strobe_alarm_switch")
                            )
                        }
                    }
                }
            }

            // Local Intruder Photo Retention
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
                        Text(
                            text = "INTRUDER PHOTO RETENTION",
                            style = MaterialTheme.typography.labelLarge,
                            color = SentinelCyan
                        )
                        Text(
                            text = "Automatically prune local intruder JPEGs older than:",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SentinelTextSecondary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf(7, 30, 90).forEach { days ->
                                val selected = settings.autoDeletePhotosDays == days
                                FilterChip(
                                    selected = selected,
                                    onClick = { viewModel.setAutoDeleteDays(days) },
                                    label = { Text("$days days") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = SentinelCyanContainer,
                                        selectedLabelColor = SentinelCyan
                                    ),
                                    modifier = Modifier.testTag("retention_chip_$days")
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showVerifyCurrentPinForChange) {
        PinVerificationDialog(
            title = "Verify Current PIN",
            subtitle = "Enter your existing App Security PIN to set a new PIN.",
            onVerify = { pin -> viewModel.verifyPinWithLockout(pin) },
            onSuccess = {
                showVerifyCurrentPinForChange = false
                showCreateNewPinDialog = true
            },
            onDismiss = { showVerifyCurrentPinForChange = false }
        )
    }

    if (showCreateNewPinDialog) {
        CreatePinDialog(
            onPinCreated = { newPin ->
                viewModel.updateSecurityPin(newPin) {
                    showCreateNewPinDialog = false
                }
            },
            onDismiss = { showCreateNewPinDialog = false }
        )
    }
}

@Composable
private fun CreatePinDialog(
    onPinCreated: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var firstPin by remember { mutableStateOf<String?>(null) }
    var activePin by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SentinelSurfaceElevated,
        title = {
            Text(
                text = if (firstPin == null) "Enter New Security PIN" else "Confirm Security PIN",
                style = MaterialTheme.typography.titleLarge,
                color = SentinelTextPrimary
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (firstPin == null) "Choose 4 to 6 digits." else "Re-enter the same PIN to confirm.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SentinelTextSecondary
                )
                if (errorText != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = errorText!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelCrimson
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                NumericPinPad(
                    pinValue = activePin,
                    onDigitPress = {
                        errorText = null
                        if (activePin.length < 6) activePin += it
                    },
                    onBackspace = { if (activePin.isNotEmpty()) activePin = activePin.dropLast(1) },
                    onSubmit = {
                        if (firstPin == null) {
                            firstPin = activePin
                            activePin = ""
                        } else if (firstPin == activePin) {
                            onPinCreated(activePin)
                        } else {
                            errorText = "PINs did not match. Start again."
                            firstPin = null
                            activePin = ""
                        }
                    }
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
