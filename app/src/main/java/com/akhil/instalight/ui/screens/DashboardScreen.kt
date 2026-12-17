package com.akhil.instalight.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PlayDisabled
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.akhil.instalight.core.utils.TimeFormatter
import com.akhil.instalight.ui.MainUiState
import kotlin.math.roundToInt

private val DURATION_PRESETS_MIN = listOf(15, 30, 60, 120, 360, 1440)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    state: MainUiState,
    onSelectDurationMinutes: (Int) -> Unit,
    onStartRestrictedMode: () -> Boolean,
    onDismissBanner: () -> Unit,
    onOpenPermissions: () -> Unit,
    onToggleYoutubeShorts: (Boolean) -> Unit,
    onToggleInstagramReels: (Boolean) -> Unit,
    onToggleAllowShared: (Boolean) -> Unit,
    onToggleSettingsGuard: (Boolean) -> Unit
) {
    var showConfirmLockDialog by remember { mutableStateOf(false) }
    var showCustomDuration by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (!state.permissions.coreReady) {
            PermissionWarningCard(
                accessibilityEnabled = state.permissions.accessibilityEnabled,
                batteryIgnored = state.permissions.batteryOptimizationIgnored,
                onOpenPermissions = onOpenPermissions
            )
        }

        state.statusBannerMessage?.let { msg ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer
                ),
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = msg,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onDismissBanner) {
                        Text("OK")
                    }
                }
            }
        }

        // Status Hero Card
        HeroStatusCard(state = state)

        // Duration Picker & Lock Trigger (Only interactive when Unlocked)
        if (!state.isLocked) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Timer,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Lock Duration",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Text(
                        text = "Once started, Restricted Mode stays strictly locked until the countdown finishes. There is no early unlock.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        DURATION_PRESETS_MIN.forEach { minutes ->
                            val selected = state.selectedDurationMinutes == minutes && !showCustomDuration
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    showCustomDuration = false
                                    onSelectDurationMinutes(minutes)
                                },
                                label = {
                                    Text(TimeFormatter.formatDurationLabel(minutes * 60_000L))
                                }
                            )
                        }
                        FilterChip(
                            selected = showCustomDuration,
                            onClick = { showCustomDuration = !showCustomDuration },
                            label = { Text("Custom") }
                        )
                    }

                    if (showCustomDuration) {
                        val sliderMinutes = state.selectedDurationMinutes.coerceIn(5, 24 * 60)
                        Column {
                            Text(
                                text = "Custom lock: ${TimeFormatter.formatDurationLabel(sliderMinutes * 60_000L)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Slider(
                                value = sliderMinutes.toFloat(),
                                onValueChange = { onSelectDurationMinutes((it / 5f).roundToInt() * 5) },
                                valueRange = 5f..(24f * 60f)
                            )
                        }
                    }

                    Button(
                        onClick = { showConfirmLockDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Lock Restricted Mode (${TimeFormatter.formatDurationLabel(state.selectedDurationMinutes * 60_000L)})",
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        // Today's Statistics
        StatsRowCard(state = state)

        // Rules Card (locked during active timer)
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Blocking Rules",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (state.isLocked) {
                        Surface(
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Lock,
                                    contentDescription = null,
                                    modifier = Modifier.size(12.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                                Text(
                                    text = "Locked",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }

                RuleToggleRow(
                    title = "Block YouTube Shorts",
                    subtitle = "Blocks Shorts tab and endless Shorts feed while keeping regular videos playable",
                    checked = state.config.blockYoutubeShorts,
                    enabled = !state.isLocked,
                    onCheckedChange = onToggleYoutubeShorts
                )
                HorizontalDivider()
                RuleToggleRow(
                    title = "Block Instagram Reels & Videos",
                    subtitle = "Allows scrolling in Instagram Home feed; blocks Reels tab and prevents swiping up/down inside any opened Reel",
                    checked = state.config.blockInstagramReels,
                    enabled = !state.isLocked,
                    onCheckedChange = onToggleInstagramReels
                )
                HorizontalDivider()
                RuleToggleRow(
                    title = "Allow Single Opened Reel / Shared Link",
                    subtitle = "Lets you view one opened Reel (DM, URL, or tap) or shared Short, then automatically hits Back on any vertical swipe",
                    checked = state.config.allowSharedLinks,
                    enabled = !state.isLocked,
                    onCheckedChange = onToggleAllowShared
                )
                HorizontalDivider()
                RuleToggleRow(
                    title = "Settings Guard Reminder",
                    subtitle = "Shows a focus reminder if you open ZeroScroll.'s Accessibility or App Info page",
                    checked = state.config.settingsGuardReminder,
                    enabled = !state.isLocked,
                    onCheckedChange = onToggleSettingsGuard
                )
            }
        }

        Spacer(Modifier.height(12.dp))
    }

    if (showConfirmLockDialog) {
        val durationText = TimeFormatter.formatDurationLabel(state.selectedDurationMinutes * 60_000L)
        AlertDialog(
            onDismissRequest = { showConfirmLockDialog = false },
            icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
            title = { Text("Start Restricted Mode?") },
            text = {
                Text(
                    "ZeroScroll. will lock YouTube Shorts and Instagram Reels for $durationText.\n\n" +
                        "You will NOT be able to pause, cancel, or unlock these rules until the timer reaches 00:00:00."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showConfirmLockDialog = false
                        onStartRestrictedMode()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text("Lock Now")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmLockDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun HeroStatusCard(state: MainUiState) {
    val locked = state.isLocked
    val containerColor = if (locked) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val contentColor = if (locked) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (locked) Icons.Rounded.Shield else Icons.Rounded.LockOpen,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(28.dp)
                )
                Column {
                    Text(
                        text = if (locked) "RESTRICTED MODE ACTIVE" else "UNLOCKED • STANDBY",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = contentColor
                    )
                    Text(
                        text = if (locked) {
                            "Blocking active until timer completes"
                        } else {
                            "Select a duration below to lock focus mode"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor.copy(alpha = 0.8f)
                    )
                }
            }

            if (locked) {
                Text(
                    text = TimeFormatter.formatCountdown(state.remainingMs),
                    style = MaterialTheme.typography.displayMedium.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    ),
                    color = contentColor
                )

                val total = state.config.lockDurationMs.coerceAtLeast(1L).toFloat()
                val progress = ((total - state.remainingMs.toFloat()) / total).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = contentColor.copy(alpha = 0.2f)
                )

                Text(
                    text = "Strict Lock: Cannot be turned off early. Rules return to normal automatically at 00:00:00.",
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor.copy(alpha = 0.9f)
                )
            }
        }
    }
}

@Composable
private fun PermissionWarningCard(
    accessibilityEnabled: Boolean,
    batteryIgnored: Boolean,
    onOpenPermissions: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "Setup Required",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer
                )
            }
            val missing = buildList {
                if (!accessibilityEnabled) add("Accessibility Guard")
                if (!batteryIgnored) add("Battery Optimization Exemption")
            }.joinToString(" & ")
            Text(
                text = "Enable $missing so ZeroScroll. can reliably block Shorts and Reels.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            OutlinedButton(onClick = onOpenPermissions) {
                Text("Open Permission Health Check")
            }
        }
    }
}

@Composable
private fun StatsRowCard(state: MainUiState) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        StatMiniCard(
            modifier = Modifier.weight(1f),
            label = "YT Shorts\nBlocked",
            value = state.todayStats.youtubeBlocked.toString(),
            icon = Icons.Rounded.PlayDisabled
        )
        StatMiniCard(
            modifier = Modifier.weight(1f),
            label = "IG Reels\nBlocked",
            value = state.todayStats.instagramBlocked.toString(),
            icon = Icons.Rounded.Block
        )
        StatMiniCard(
            modifier = Modifier.weight(1f),
            label = "Shared\nSingle",
            value = state.todayStats.sharedWatched.toString(),
            icon = Icons.Rounded.CheckCircle
        )
    }
}

@Composable
private fun StatMiniCard(
    modifier: Modifier,
    label: String,
    value: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RuleToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}
