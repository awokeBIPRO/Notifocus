package com.notifocus.app.ui.screens

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notifocus.app.BuildConfig
import com.notifocus.app.service.NotifocusListenerService
import com.notifocus.app.updater.InstallerInspectorSnapshot
import com.notifocus.app.usage.ChatInspectorSnapshot
import com.notifocus.app.usage.DurationFormatter
import com.notifocus.app.wellbeing.PowerSnapshot
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    masterEnabled: Boolean,
    autoUpdateEnabled: Boolean,
    callRecordingEnabled: Boolean,
    deviceAlias: String,
    hasNotificationAccess: Boolean,
    isBatteryUnrestricted: Boolean,
    isServiceConnected: Boolean,
    canInstallUnknownApps: Boolean,
    isAccessibilityEnabled: Boolean,
    isPushConnected: Boolean,
    updateStatus: String,
    lastChatSnapshot: ChatInspectorSnapshot?,
    lastInstallerSnapshot: InstallerInspectorSnapshot?,
    onCapturePowerSnapshot: () -> PowerSnapshot,
    onMasterToggle: (Boolean) -> Unit,
    onAutoUpdateToggle: (Boolean) -> Unit,
    onCallRecordingToggle: (Boolean) -> Unit,
    onSaveDeviceAlias: (String) -> Unit,
    onCheckUpdatesNow: () -> Unit
) {
    val context = LocalContext.current
    var aliasInput by remember { mutableStateOf(deviceAlias) }
    var powerSnapshot by remember { mutableStateOf(onCapturePowerSnapshot()) }
    LaunchedEffect(deviceAlias) {
        aliasInput = deviceAlias
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Auto-Clear Protection",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Temporarily pause or resume all rules without deleting them",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = masterEnabled,
                        onCheckedChange = onMasterToggle
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Silent Local Call Recording",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Silently record active Phone, WhatsApp & Instagram calls to local storage",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = callRecordingEnabled,
                        onCheckedChange = onCallRecordingToggle
                    )
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Remote Auto-Update (Instant Push)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Zero-polling SSE stream • auto-downloads & taps Update",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoUpdateEnabled,
                            onCheckedChange = onAutoUpdateToggle
                        )
                    }

                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Instant Push: ${if (isPushConnected) "Connected" else "Disconnected"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Status: $updateStatus",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Install Unknown Apps: ${if (canInstallUnknownApps) "Allowed" else "Not allowed"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Auto-Tap Accessibility: ${if (isAccessibilityEnabled) "Enabled" else "Disabled"}",
                        style = MaterialTheme.typography.bodyMedium
                    )

                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = aliasInput,
                            onValueChange = { aliasInput = it },
                            label = { Text("Device ID (for targeted push)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Button(
                            onClick = {
                                onSaveDeviceAlias(aliasInput)
                                Toast.makeText(context, "Device ID saved", Toast.LENGTH_SHORT).show()
                            }
                        ) {
                            Text("Save")
                        }
                    }

                    Spacer(Modifier.height(10.dp))
                    if (!canInstallUnknownApps) {
                        Button(
                            onClick = {
                                val intent = Intent(
                                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                                    Uri.parse("package:${context.packageName}")
                                )
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Allow Install Unknown Apps")
                        }
                        Spacer(Modifier.height(8.dp))
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (isAccessibilityEnabled) "Accessibility Settings (Enabled)"
                            else "Enable Auto-Tap Accessibility Service"
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            onCheckUpdatesNow()
                            Toast.makeText(context, "Checking for missed updates...", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Check & Install Update Now")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            val snap = lastInstallerSnapshot
                            if (snap == null) {
                                Toast.makeText(
                                    context,
                                    "Trigger an update first so the installer dialog is captured",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                val text = buildString {
                                    appendLine("installerPkg=${snap.packageName}")
                                    appendLine("--- installer nodes ---")
                                    appendLine(snap.nodeSummary)
                                }
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Installer Snapshot", text))
                                Toast.makeText(context, "Copied package installer snapshot", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Copy Last Installer Snapshot")
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Notifocus Battery & Power Monitor",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        OutlinedButton(onClick = { powerSnapshot = onCapturePowerSnapshot() }) {
                            Text("Refresh")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Process Uptime: ${DurationFormatter.format(powerSnapshot.uptimeMs)}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "App CPU Used: ${powerSnapshot.appCpuMs} ms (${String.format(Locale.US, "%.3f", powerSnapshot.cpuUsagePercent)}% of uptime)",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Est. Notifocus Drain: ${String.format(Locale.US, "%.2f", powerSnapshot.estimatedDrainMah)} mAh (~${String.format(Locale.US, "%.3f", powerSnapshot.estimatedPercentPerHour)}%/hr)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Events Handled: ${powerSnapshot.accessibilityEvents} UI • ${powerSnapshot.notificationEvents} Notifs • ${powerSnapshot.dbWrites} DB writes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (powerSnapshot.batteryLevelPercent >= 0) {
                        val currentText = powerSnapshot.deviceCurrentMa?.let {
                            " • Live draw: ${String.format(Locale.US, "%.0f", kotlin.math.abs(it))} mA"
                        }.orEmpty()
                        Text(
                            text = "Device Battery: ${powerSnapshot.batteryLevelPercent}%$currentText",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Service Diagnostics",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Notification Access: ${if (hasNotificationAccess) "Granted" else "Not granted"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Listener Service: ${if (isServiceConnected) "Connected" else "Disconnected"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Battery Optimization: ${if (isBatteryUnrestricted) "Unrestricted (Recommended)" else "Restricted"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            )
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Open Notification Access Settings")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            NotifocusListenerService.requestRebindService(context)
                            Toast.makeText(context, "Requested Android to rebind listener", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Rebind Listener Service")
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            @SuppressLint("BatteryLife")
                            val directIntent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                            runCatching {
                                if (!isBatteryUnrestricted) {
                                    context.startActivity(directIntent)
                                } else {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }
                            }.onFailure {
                                runCatching {
                                    context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                }.onFailure {
                                    Toast.makeText(context, "Open Battery settings manually for Notifocus", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (isBatteryUnrestricted) "Open Battery Optimization Settings"
                            else "Disable Battery Restrictions (1-Tap)"
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            val snap = lastChatSnapshot
                            if (snap == null) {
                                Toast.makeText(
                                    context,
                                    "Open a WhatsApp or Instagram chat first, then tap again",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } else {
                                val text = buildString {
                                    appendLine("pkg=${snap.packageName}")
                                    appendLine("detectedChat=${snap.detectedChatName}")
                                    appendLine("hasComposer=${snap.hasComposer}")
                                    appendLine("--- nodes ---")
                                    appendLine(snap.nodeSummary)
                                }
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Chat View-ID Snapshot", text))
                                Toast.makeText(context, "Copied chat view-ID snapshot", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Copy Last Chat View-ID Snapshot")
                    }
                }
            }

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Privacy & Reliability",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "• All notification rules and cleared logs stay strictly on your phone.\n" +
                            "• Internet is used only for the private instant-push update stream and downloading your signed GitHub Release APKs.\n" +
                            "• The Accessibility Service only activates during a 45-second window right when Notifocus launches its own update.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Notifocus v${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE}, ${BuildConfig.BUILD_TYPE})",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
