package com.notifocus.app.ui.screens

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.ChatActivityEventEntity
import com.notifocus.app.data.ChatEventType
import com.notifocus.app.data.ChatSessionEntity
import com.notifocus.app.data.ChatUsageSummary
import com.notifocus.app.ui.UsageTimeRange
import com.notifocus.app.usage.DurationFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageScreen(
    usageItems: List<ChatUsageSummary>,
    chatSessions: List<ChatSessionEntity>,
    chatActivityEvents: List<ChatActivityEventEntity>,
    selectedRange: UsageTimeRange,
    isAccessibilityEnabled: Boolean,
    onSelectRange: (UsageTimeRange) -> Unit,
    onDeleteChatUsage: (String, String) -> Unit,
    onDeleteSession: (Long) -> Unit,
    onDeleteActivityEvent: (Long) -> Unit,
    onClearAllUsage: () -> Unit
) {
    val context = LocalContext.current
    var selectedSubTab by remember { mutableIntStateOf(0) } // 0=Summary, 1=Sessions, 2=Seen & Sent
    var selectedAppFilter by remember { mutableStateOf<String?>(null) }
    var activityTypeFilter by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val filteredUsage = remember(usageItems, selectedAppFilter) {
        when (selectedAppFilter) {
            null -> usageItems
            "WhatsApp" -> usageItems.filter {
                it.packageName == AppPresets.WHATSAPP || it.packageName == AppPresets.WHATSAPP_BUSINESS
            }
            "Instagram" -> usageItems.filter { it.packageName == AppPresets.INSTAGRAM }
            else -> usageItems
        }
    }

    val filteredSessions = remember(chatSessions, selectedAppFilter) {
        when (selectedAppFilter) {
            null -> chatSessions
            "WhatsApp" -> chatSessions.filter {
                it.packageName == AppPresets.WHATSAPP || it.packageName == AppPresets.WHATSAPP_BUSINESS
            }
            "Instagram" -> chatSessions.filter { it.packageName == AppPresets.INSTAGRAM }
            else -> chatSessions
        }
    }

    val filteredEvents = remember(chatActivityEvents, selectedAppFilter, activityTypeFilter) {
        chatActivityEvents.filter { evt ->
            val appMatches = when (selectedAppFilter) {
                null -> true
                "WhatsApp" -> evt.packageName == AppPresets.WHATSAPP || evt.packageName == AppPresets.WHATSAPP_BUSINESS
                "Instagram" -> evt.packageName == AppPresets.INSTAGRAM
                else -> true
            }
            val typeMatches = activityTypeFilter == null || evt.eventType == activityTypeFilter
            appMatches && typeMatches
        }
    }

    val totalDurationMs = remember(filteredUsage) { filteredUsage.sumOf { it.totalDurationMs } }
    val maxDurationMs = remember(filteredUsage) {
        (filteredUsage.maxOfOrNull { it.totalDurationMs } ?: 1L).coerceAtLeast(1L)
    }

    val dateTimeFmt = remember { SimpleDateFormat("MMM d, h:mm:ss a", Locale.getDefault()) }
    val timeOnlyFmt = remember { SimpleDateFormat("h:mm:ss a", Locale.getDefault()) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Chat Usage & Timeline", fontWeight = FontWeight.Bold)
                        Text(
                            text = "WhatsApp & Instagram • Time, Opened & Sent",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (usageItems.isNotEmpty() || chatSessions.isNotEmpty() || chatActivityEvents.isNotEmpty()) {
                        IconButton(onClick = { showClearConfirm = true }) {
                            Icon(Icons.Default.DeleteSweep, contentDescription = "Clear usage stats")
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            TabRow(selectedTabIndex = selectedSubTab) {
                Tab(
                    selected = selectedSubTab == 0,
                    onClick = { selectedSubTab = 0 },
                    text = { Text("Summary") }
                )
                Tab(
                    selected = selectedSubTab == 1,
                    onClick = { selectedSubTab = 1 },
                    text = { Text("Sessions") }
                )
                Tab(
                    selected = selectedSubTab == 2,
                    onClick = { selectedSubTab = 2 },
                    text = { Text("Seen & Sent") }
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (!isAccessibilityEnabled) {
                    item {
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Warning,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Accessibility Service Required",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = "Enable Notifocus Assistant in Accessibility Settings to track chat usage, open/close timestamps, and sent replies.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Spacer(Modifier.height(10.dp))
                                Button(
                                    onClick = {
                                        runCatching {
                                            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                        }
                                    }
                                ) {
                                    Text("Enable Accessibility Service")
                                }
                            }
                        }
                    }
                }

                // App filter chips (shared across all 3 sub-tabs)
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = selectedAppFilter == null,
                            onClick = { selectedAppFilter = null },
                            label = { Text("All Apps") }
                        )
                        FilterChip(
                            selected = selectedAppFilter == "WhatsApp",
                            onClick = {
                                selectedAppFilter = if (selectedAppFilter == "WhatsApp") null else "WhatsApp"
                            },
                            label = { Text("WhatsApp") }
                        )
                        FilterChip(
                            selected = selectedAppFilter == "Instagram",
                            onClick = {
                                selectedAppFilter = if (selectedAppFilter == "Instagram") null else "Instagram"
                            },
                            label = { Text("Instagram") }
                        )
                    }
                }

                when (selectedSubTab) {
                    0 -> {
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = selectedRange.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = DurationFormatter.format(totalDurationMs),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "across ${filteredUsage.size} chat${if (filteredUsage.size == 1) "" else "s"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }

                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(UsageTimeRange.entries) { range ->
                                    FilterChip(
                                        selected = selectedRange == range,
                                        onClick = { onSelectRange(range) },
                                        label = { Text(range.label) }
                                    )
                                }
                            }
                        }

                        if (filteredUsage.isEmpty()) {
                            item {
                                EmptyUsagePlaceholder(
                                    title = "No chat usage tracked yet",
                                    body = "Open any chat in WhatsApp or Instagram and spend a few seconds in it. Time spent per person will appear here automatically."
                                )
                            }
                        } else {
                            items(
                                items = filteredUsage,
                                key = { "${it.packageName}|${it.chatName}" }
                            ) { item ->
                                ChatUsageCard(
                                    item = item,
                                    progress = (item.totalDurationMs.toFloat() / maxDurationMs.toFloat()).coerceIn(0.03f, 1f),
                                    onDelete = { onDeleteChatUsage(item.packageName, item.chatName) }
                                )
                            }
                        }
                    }

                    1 -> {
                        if (filteredSessions.isEmpty()) {
                            item {
                                EmptyUsagePlaceholder(
                                    title = "No chat sessions recorded yet",
                                    body = "Every time you open and close a WhatsApp or Instagram chat, the exact Open → Close timestamps and duration will appear here."
                                )
                            }
                        } else {
                            items(items = filteredSessions, key = { it.id }) { session ->
                                ChatSessionCard(
                                    session = session,
                                    openedFormatted = dateTimeFmt.format(Date(session.openedAt)),
                                    closedFormatted = timeOnlyFmt.format(Date(session.closedAt)),
                                    onDelete = { onDeleteSession(session.id) }
                                )
                            }
                        }
                    }

                    2 -> {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = activityTypeFilter == null,
                                    onClick = { activityTypeFilter = null },
                                    label = { Text("All") }
                                )
                                FilterChip(
                                    selected = activityTypeFilter == ChatEventType.CHAT_OPENED,
                                    onClick = {
                                        activityTypeFilter = if (activityTypeFilter == ChatEventType.CHAT_OPENED) null else ChatEventType.CHAT_OPENED
                                    },
                                    label = { Text("Opened / Seen") }
                                )
                                FilterChip(
                                    selected = activityTypeFilter == ChatEventType.MESSAGE_SENT,
                                    onClick = {
                                        activityTypeFilter = if (activityTypeFilter == ChatEventType.MESSAGE_SENT) null else ChatEventType.MESSAGE_SENT
                                    },
                                    label = { Text("Message Sent") }
                                )
                            }
                        }

                        if (filteredEvents.isEmpty()) {
                            item {
                                EmptyUsagePlaceholder(
                                    title = "No opened or sent events yet",
                                    body = "Whenever you open someone's chat (seen time) or send them a message in WhatsApp or Instagram, the exact timestamp is logged here."
                                )
                            }
                        } else {
                            items(items = filteredEvents, key = { it.id }) { event ->
                                ChatActivityEventCard(
                                    event = event,
                                    timeFormatted = dateTimeFmt.format(Date(event.timestamp)),
                                    onDelete = { onDeleteActivityEvent(event.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear all chat usage & timeline?") },
            text = { Text("This will reset all tracked WhatsApp and Instagram time totals, open/close sessions, and seen/sent timestamps.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onClearAllUsage()
                        showClearConfirm = false
                    }
                ) {
                    Text("Clear All", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun EmptyUsagePlaceholder(title: String, body: String) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChatUsageCard(
    item: ChatUsageSummary,
    progress: Float,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.chatName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.appName} • ${item.totalSessions} visit${if (item.totalSessions == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = DurationFormatter.format(item.totalDurationMs),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    IconButton(onClick = onDelete) {
                        Icon(
                            Icons.Default.Delete,
                            contentDescription = "Remove chat stats",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ChatSessionCard(
    session: ChatSessionEntity,
    openedFormatted: String,
    closedFormatted: String,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.chatName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${session.appName} • $openedFormatted → $closedFormatted",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = DurationFormatter.format(session.durationMs),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Default.Delete,
                        contentDescription = "Delete session",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ChatActivityEventCard(
    event: ChatActivityEventEntity,
    timeFormatted: String,
    onDelete: () -> Unit
) {
    val isSent = event.eventType == ChatEventType.MESSAGE_SENT
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isSent) Icons.Default.Send else Icons.Default.Visibility,
                    contentDescription = null,
                    tint = if (isSent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = event.chatName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${if (isSent) "Message sent" else "Chat opened / seen"} • ${event.appName}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = timeFormatted,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Default.Delete,
                    contentDescription = "Delete event",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
