package com.notifocus.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.FilterRuleEntity
import com.notifocus.app.data.MatchField
import com.notifocus.app.data.MatchType
import com.notifocus.app.ui.InstalledAppInfo

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RuleEditorDialog(
    initialRule: FilterRuleEntity?,
    installedApps: List<InstalledAppInfo>,
    onDismiss: () -> Unit,
    onSave: (FilterRuleEntity) -> Unit
) {
    var name by remember { mutableStateOf(initialRule?.name ?: "") }
    var matchQuery by remember { mutableStateOf(initialRule?.matchQuery ?: "") }
    var matchField by remember { mutableStateOf(initialRule?.matchField ?: MatchField.TITLE_OR_SENDER) }
    var matchType by remember { mutableStateOf(initialRule?.matchType ?: MatchType.CONTAINS) }
    var selectedPackages by remember {
        mutableStateOf(
            initialRule?.packageNameSet()
                ?: setOf(AppPresets.WHATSAPP, AppPresets.INSTAGRAM)
        )
    }
    var ignoreOngoing by remember { mutableStateOf(initialRule?.ignoreOngoing ?: true) }
    var showAppPicker by remember { mutableStateOf(false) }

    val effectiveQuery = matchQuery.trim().ifEmpty { name.trim() }
    val canSave = effectiveQuery.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initialRule == null) "New Clear Rule" else "Edit Rule",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { newName ->
                        val wasSynced = matchQuery == name || matchQuery.isBlank()
                        name = newName
                        if (initialRule == null && wasSynced) {
                            matchQuery = newName
                        }
                    },
                    label = { Text("Person / Rule Name") },
                    placeholder = { Text("e.g. Alex") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = matchQuery,
                    onValueChange = { matchQuery = it },
                    label = { Text("Match Text (Name, Username, or Keyword)") },
                    placeholder = { Text("e.g. Alex or alex_99") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Target Apps",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = selectedPackages.isEmpty(),
                        onClick = { selectedPackages = emptySet() },
                        label = { Text("Any App") }
                    )
                    AppPresets.quickPresets.forEach { preset ->
                        val isSelected = preset.packageName in selectedPackages
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                selectedPackages = if (isSelected) {
                                    selectedPackages - preset.packageName
                                } else {
                                    selectedPackages + preset.packageName
                                }
                            },
                            label = { Text(preset.displayName) }
                        )
                    }
                    // Show any custom-picked packages not in quickPresets
                    val presetPkgs = AppPresets.quickPresets.map { it.packageName }.toSet()
                    selectedPackages.filter { it !in presetPkgs }.forEach { customPkg ->
                        val appLabel = installedApps.firstOrNull { it.packageName == customPkg }?.appName
                            ?: customPkg.substringAfterLast('.')
                        FilterChip(
                            selected = true,
                            onClick = { selectedPackages = selectedPackages - customPkg },
                            label = { Text("$appLabel ×") }
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showAppPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Pick From Installed Apps")
                }

                HorizontalDivider()

                Text(
                    text = "Match Where",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MatchField.entries.forEach { field ->
                        FilterChip(
                            selected = matchField == field,
                            onClick = { matchField = field },
                            label = { Text(field.label) }
                        )
                    }
                }

                Text(
                    text = "Match Mode",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    MatchType.entries.forEach { type ->
                        FilterChip(
                            selected = matchType == type,
                            onClick = { matchType = type },
                            label = { Text(type.label) }
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ignore ongoing notifications",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            text = "Keeps active calls or persistent notifications untouched",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = ignoreOngoing,
                        onCheckedChange = { ignoreOngoing = it }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = canSave,
                onClick = {
                    val ruleName = name.trim().ifEmpty { effectiveQuery }
                    val rule = (initialRule ?: FilterRuleEntity(name = ruleName, matchQuery = effectiveQuery)).copy(
                        name = ruleName,
                        matchQuery = effectiveQuery,
                        matchField = matchField,
                        matchType = matchType,
                        packageNames = selectedPackages.sorted().joinToString(","),
                        ignoreOngoing = ignoreOngoing
                    )
                    onSave(rule)
                }
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )

    if (showAppPicker) {
        InstalledAppPickerDialog(
            installedApps = installedApps,
            selectedPackages = selectedPackages,
            onTogglePackage = { pkg ->
                selectedPackages = if (pkg in selectedPackages) {
                    selectedPackages - pkg
                } else {
                    selectedPackages + pkg
                }
            },
            onDismiss = { showAppPicker = false }
        )
    }
}

@Composable
private fun InstalledAppPickerDialog(
    installedApps: List<InstalledAppInfo>,
    selectedPackages: Set<String>,
    onTogglePackage: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var search by remember { mutableStateOf("") }
    val filtered = remember(installedApps, search) {
        val q = search.trim()
        if (q.isEmpty()) installedApps
        else installedApps.filter {
            it.appName.contains(q, ignoreCase = true) ||
                it.packageName.contains(q, ignoreCase = true)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select Apps") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search installed apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                ) {
                    items(filtered, key = { it.packageName }) { app ->
                        val checked = app.packageName in selectedPackages
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onTogglePackage(app.packageName) }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onTogglePackage(app.packageName) }
                            )
                            Column(modifier = Modifier.padding(start = 8.dp)) {
                                Text(app.appName, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    )
}
