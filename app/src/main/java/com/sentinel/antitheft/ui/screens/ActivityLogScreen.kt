package com.sentinel.antitheft.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Security
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.sentinel.antitheft.data.SecurityEventEntity
import com.sentinel.antitheft.data.SecurityEventType
import com.sentinel.antitheft.ui.components.EventDetailDialog
import com.sentinel.antitheft.ui.components.PinVerificationDialog
import com.sentinel.antitheft.ui.components.SecurityEventCard
import com.sentinel.antitheft.ui.theme.SentinelCrimson
import com.sentinel.antitheft.ui.theme.SentinelCyan
import com.sentinel.antitheft.ui.theme.SentinelCyanContainer
import com.sentinel.antitheft.ui.theme.SentinelObsidian
import com.sentinel.antitheft.ui.theme.SentinelOutline
import com.sentinel.antitheft.ui.theme.SentinelSurface
import com.sentinel.antitheft.ui.theme.SentinelTextMuted
import com.sentinel.antitheft.ui.theme.SentinelTextPrimary
import com.sentinel.antitheft.ui.viewmodel.EventFilter
import com.sentinel.antitheft.ui.viewmodel.SentinelUiState
import com.sentinel.antitheft.ui.viewmodel.SentinelViewModel

@Composable
fun ActivityLogScreen(
    uiState: SentinelUiState,
    events: List<SecurityEventEntity>,
    viewModel: SentinelViewModel
) {
    var selectedEvent by remember { mutableStateOf<SecurityEventEntity?>(null) }
    var showPinToClearDialog by remember { mutableStateOf(false) }

    val filteredEvents = remember(events, uiState.selectedFilter) {
        when (uiState.selectedFilter) {
            EventFilter.ALL -> events
            EventFilter.ALERTS -> events.filter {
                it.eventType in setOf(
                    SecurityEventType.WRONG_PASSWORD.name,
                    SecurityEventType.ALARM_TRIGGERED.name,
                    SecurityEventType.ALARM_DISARMED.name
                )
            }
            EventFilter.PHOTOS -> events.filter {
                it.eventType in setOf(
                    SecurityEventType.INTRUDER_PHOTO_CAPTURED.name,
                    SecurityEventType.CAMERA_BLOCKED.name,
                    SecurityEventType.DIAGNOSTIC_TEST.name
                )
            }
            EventFilter.EMAIL -> events.filter {
                it.eventType in setOf(
                    SecurityEventType.EMAIL_SENT.name,
                    SecurityEventType.EMAIL_FAILED.name,
                    SecurityEventType.GMAIL_CONNECTED.name,
                    SecurityEventType.GMAIL_DISCONNECTED.name
                )
            }
            EventFilter.SYSTEM -> events.filter {
                it.eventType in setOf(
                    SecurityEventType.DEVICE_ADMIN_ENABLED.name,
                    SecurityEventType.DEVICE_ADMIN_DISABLED.name,
                    SecurityEventType.PIN_UPDATED.name
                )
            }
        }
    }

    Box(
        contentAlignment = Alignment.TopCenter,
        modifier = Modifier
            .fillMaxSize()
            .background(SentinelObsidian)
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxSize()
                .testTag("activity_log_screen")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                Column {
                    Text(
                        text = "Security Activity Log",
                        style = MaterialTheme.typography.headlineMedium,
                        color = SentinelTextPrimary
                    )
                    Text(
                        text = "${filteredEvents.size} recorded event(s)",
                        style = MaterialTheme.typography.labelMedium,
                        color = SentinelCyan
                    )
                }
                if (events.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            if (uiState.settings.isPinConfigured) {
                                showPinToClearDialog = true
                            } else {
                                viewModel.clearAllEvents()
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("clear_logs_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = "Clear security logs",
                            tint = SentinelCrimson
                        )
                    }
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                EventFilter.entries.forEach { filter ->
                    val selected = uiState.selectedFilter == filter
                    FilterChip(
                        selected = selected,
                        onClick = { viewModel.setEventFilter(filter) },
                        label = { Text(filter.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = SentinelCyanContainer,
                            selectedLabelColor = SentinelCyan
                        ),
                        modifier = Modifier.testTag("log_filter_${filter.name}")
                    )
                }
            }

            if (filteredEvents.isEmpty()) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SentinelSurface),
                        border = BorderStroke(1.dp, SentinelOutline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = "Empty activity log",
                                tint = SentinelCyan,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No Events Match This Filter",
                                style = MaterialTheme.typography.titleLarge,
                                color = SentinelTextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Failed unlock attempts, captured photos, GPS coordinates, alarm triggers, and Gmail dispatches are recorded locally in Room.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SentinelTextMuted
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(filteredEvents, key = { it.id }) { event ->
                        SecurityEventCard(
                            event = event,
                            onClick = { selectedEvent = event }
                        )
                    }
                }
            }
        }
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

    if (showPinToClearDialog) {
        PinVerificationDialog(
            title = "Authorize Log Wipe",
            subtitle = "Enter your App Security PIN to delete all recorded security events.",
            onVerify = { pin -> viewModel.verifyPinWithLockout(pin) },
            onSuccess = {
                showPinToClearDialog = false
                viewModel.clearAllEvents()
            },
            onDismiss = { showPinToClearDialog = false }
        )
    }
}
