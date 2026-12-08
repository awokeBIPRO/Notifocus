package com.notifocus.app.ui.screens

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.FilterRuleEntity
import com.notifocus.app.ui.InstalledAppInfo

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RulesScreen(
    rules: List<FilterRuleEntity>,
    totalCleared: Int,
    masterEnabled: Boolean,
    hasNotificationAccess: Boolean,
    isBatteryUnrestricted: Boolean,
    isServiceConnected: Boolean,
    installedApps: List<InstalledAppInfo>,
    onMasterToggle: (Boolean) -> Unit,
    onSaveRule: (FilterRuleEntity) -> Unit,
    onDeleteRule: (FilterRuleEntity) -> Unit,
    onToggleRule: (Long, Boolean) -> Unit,
    onRequestLoadApps: () -> Unit
) {
    val context = LocalContext.current
    var editingRule by remember { mutableStateOf<FilterRuleEntity?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var deletingRule by remember { mutableStateOf<FilterRuleEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Notifocus", fontWeight = FontWeight.Bold)
                        Text(
                            text = "Instant targeted notification clearing",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    onRequestLoadApps()
                    showCreateDialog = true
                }
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add rule")
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!hasNotificationAccess) {
                item {
                    PermissionWarningCard(
                        onGrantClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                            )
                        }
                    )
                }
            } else if (!isBatteryUnrestricted) {
                item {
                    BatteryRestrictionCard(
                        onDisableClick = {
                            @SuppressLint("BatteryLife")
                            val directIntent = Intent(
                                Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                Uri.parse("package:${context.packageName}")
                            )
                            runCatching {
                                context.startActivity(directIntent)
                            }.onFailure {
                                runCatching {
                                    context.startActivity(
                                        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    )
                                }
                            }
                        }
                    )
                }
            }

            item {
                StatusOverviewCard(
                    masterEnabled = masterEnabled,
                    hasNotificationAccess = hasNotificationAccess,
                    isServiceConnected = isServiceConnected,
                    activeRuleCount = rules.count { it.enabled },
                    totalCleared = totalCleared,
                    onMasterToggle = onMasterToggle
                )
            }

            if (rules.isEmpty()) {
                item {
                    EmptyRulesCard(
                        onAddClick = {
                            onRequestLoadApps()
                            showCreateDialog = true
                        }
                    )
                }
            } else {
                item {
                    Text(
                        text = "Filter Rules (${rules.size})",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }

                items(rules, key = { it.id }) { rule ->
                    RuleCard(
                        rule = rule,
                        onToggle = { enabled -> onToggleRule(rule.id, enabled) },
                        onEdit = {
                            onRequestLoadApps()
                            editingRule = rule
                        },
                        onDelete = { deletingRule = rule }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(72.dp)) }
        }
    }

    if (showCreateDialog) {
        RuleEditorDialog(
            initialRule = null,
            installedApps = installedApps,
            onDismiss = { showCreateDialog = false },
            onSave = { rule ->
                onSaveRule(rule)
                showCreateDialog = false
            }
        )
    }

    editingRule?.let { rule ->
        RuleEditorDialog(
            initialRule = rule,
            installedApps = installedApps,
            onDismiss = { editingRule = null },
            onSave = { updated ->
                onSaveRule(updated)
                editingRule = null
            }
        )
    }

    deletingRule?.let { rule ->
        AlertDialog(
            onDismissRequest = { deletingRule = null },
            title = { Text("Delete rule?") },
            text = { Text("Stop auto-clearing notifications matching \"${rule.name}\"? Existing logs will remain.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteRule(rule)
                        deletingRule = null
                    }
                ) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingRule = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun PermissionWarningCard(onGrantClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.Warning,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Notification Access Required",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Enable Notifocus in Android Notification Access settings so it can detect and clear targeted notifications instantly.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            Spacer(Modifier.height(12.dp))
            Button(onClick = onGrantClick) {
                Text("Grant Notification Access")
            }
        }
    }
}

@Composable
private fun BatteryRestrictionCard(onDisableClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Remove Battery Restrictions",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Allow Notifocus to ignore battery optimizations so Android doesn't pause instant clearing in the background.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer
            )
            Spacer(Modifier.height(10.dp))
            Button(onClick = onDisableClick) {
                Text("Disable Battery Restrictions")
            }
        }
    }
}

@Composable
private fun StatusOverviewCard(
    masterEnabled: Boolean,
    hasNotificationAccess: Boolean,
    isServiceConnected: Boolean,
    activeRuleCount: Int,
    totalCleared: Int,
    onMasterToggle: (Boolean) -> Unit
) {
    val statusText = when {
        !hasNotificationAccess -> "Permission needed"
        !masterEnabled -> "Paused by user"
        isServiceConnected -> "Active & Listening"
        else -> "Enabled (waiting for Android bind)"
    }

    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (masterEnabled && hasNotificationAccess) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant
            }
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(
                        imageVector = if (masterEnabled && hasNotificationAccess) {
                            Icons.Default.CheckCircle
                        } else {
                            Icons.Default.NotificationsOff
                        },
                        contentDescription = null,
                        modifier = Modifier.size(28.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "$activeRuleCount active rules • $totalCleared cleared",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Switch(
                    checked = masterEnabled,
                    onCheckedChange = onMasterToggle
                )
            }
        }
    }
}

@Composable
private fun EmptyRulesCard(onAddClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "No rules yet",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Add a person's name or username and pick WhatsApp, Instagram, or any app. Their notifications will be cleared in milliseconds and saved in Logs.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAddClick) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Create First Rule")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RuleCard(
    rule: FilterRuleEntity,
    onToggle: (Boolean) -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val packages = rule.packageNameSet()

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(
            containerColor = if (rule.enabled) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLowest
            }
        )
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = rule.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${rule.matchField.label} • ${rule.matchType.label}: \"${rule.matchQuery}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = rule.enabled,
                    onCheckedChange = onToggle
                )
            }

            Spacer(Modifier.height(8.dp))

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (packages.isEmpty()) {
                    AssistChip(onClick = {}, label = { Text("Any App") })
                } else {
                    packages.forEach { pkg ->
                        val label = AppPresets.knownLabel(pkg) ?: pkg.substringAfterLast('.')
                        AssistChip(onClick = {}, label = { Text(label) })
                    }
                }
            }

            Spacer(Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Cleared ${rule.clearedCount} times",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Row {
                    IconButton(onClick = onEdit) {
                        Icon(Icons.Default.Edit, contentDescription = "Edit rule")
                    }
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Delete rule",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}
