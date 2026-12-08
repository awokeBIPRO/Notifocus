package com.notifocus.app.ui.screens

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhoneAndroid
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
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.AppSessionEntity
import com.notifocus.app.data.AppUsageSummary
import com.notifocus.app.data.ChatActivityEventEntity
import com.notifocus.app.data.ChatEventType
import com.notifocus.app.data.ChatSessionEntity
import com.notifocus.app.data.ChatUsageSummary
import com.notifocus.app.data.DeviceEventType
import com.notifocus.app.data.DeviceUnlockEntity
import com.notifocus.app.data.HourlyUsageBucket
import com.notifocus.app.data.NotificationAppSummary
import com.notifocus.app.ui.UsageTimeRange
import com.notifocus.app.usage.DurationFormatter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageScreen(
    appUsageItems: List<AppUsageSummary>,
    appSessions: List<AppSessionEntity>,
    hourlyUsage: List<HourlyUsageBucket>,
    unlockCount: Int,
    deviceEvents: List<DeviceUnlockEntity>,
    notificationStats: List<NotificationAppSummary>,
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
    var selectedSubTab by remember { mutableIntStateOf(0) } // 0=Overview, 1=App Log, 2=Chats, 3=Chat Log, 4=Notifs & Unlocks
    var selectedChatAppFilter by remember { mutableStateOf<String?>(null) }
    var chatLogMode by remember { mutableIntStateOf(0) } // 0=Sessions, 1=Seen & Sent
    var activityTypeFilter by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val totalScreenMs = remember(appUsageItems) { appUsageItems.sumOf { it.totalDurationMs } }
    val totalAppLaunches = remember(appUsageItems) { appUsageItems.sumOf { it.totalLaunches } }
    val maxAppDurationMs = remember(appUsageItems) {
        (appUsageItems.maxOfOrNull { it.totalDurationMs } ?: 1L).coerceAtLeast(1L)
    }
    val totalNotifsReceived = remember(notificationStats) { notificationStats.sumOf { it.totalReceived } }
    val totalNotifsCleared = remember(notificationStats) { notificationStats.sumOf { it.totalCleared } }

    val filteredChatUsage = remember(usageItems, selectedChatAppFilter) {
        when (selectedChatAppFilter) {
            null -> usageItems
            "WhatsApp" -> usageItems.filter {
                it.packageName == AppPresets.WHATSAPP || it.packageName == AppPresets.WHATSAPP_BUSINESS
            }
            "Instagram" -> usageItems.filter { it.packageName == AppPresets.INSTAGRAM }
            else -> usageItems
        }
    }

    val filteredChatSessions = remember(chatSessions, selectedChatAppFilter) {
        when (selectedChatAppFilter) {
            null -> chatSessions
            "WhatsApp" -> chatSessions.filter {
                it.packageName == AppPresets.WHATSAPP || it.packageName == AppPresets.WHATSAPP_BUSINESS
            }
            "Instagram" -> chatSessions.filter { it.packageName == AppPresets.INSTAGRAM }
            else -> chatSessions
        }
    }

    val filteredEvents = remember(chatActivityEvents, selectedChatAppFilter, activityTypeFilter) {
        chatActivityEvents.filter { evt ->
            val appMatches = when (selectedChatAppFilter) {
                null -> true
                "WhatsApp" -> evt.packageName == AppPresets.WHATSAPP || evt.packageName == AppPresets.WHATSAPP_BUSINESS
                "Instagram" -> evt.packageName == AppPresets.INSTAGRAM
                else -> true
            }
            val typeMatches = activityTypeFilter == null || evt.eventType == activityTypeFilter
            appMatches && typeMatches
        }
    }

    val totalChatDurationMs = remember(filteredChatUsage) { filteredChatUsage.sumOf { it.totalDurationMs } }
    val maxChatDurationMs = remember(filteredChatUsage) {
        (filteredChatUsage.maxOfOrNull { it.totalDurationMs } ?: 1L).coerceAtLeast(1L)
    }

    val dateTimeFmt = remember { SimpleDateFormat("MMM d, h:mm:ss a", Locale.getDefault()) }
    val timeOnlyFmt = remember { SimpleDateFormat("h:mm:ss a", Locale.getDefault()) }

    val tabTitles = listOf("Overview", "App Log", "Chats", "Chat Log", "Notifs & Unlocks")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("My Digital Wellbeing", fontWeight = FontWeight.Bold)
                        Text(
                            text = "100% self-tracked • Zero system dependency",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { showClearConfirm = true }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = "Reset wellbeing stats")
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
            ScrollableTabRow(
                selectedTabIndex = selectedSubTab,
                edgePadding = 12.dp
            ) {
                tabTitles.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedSubTab == index,
                        onClick = { selectedSubTab = index },
                        text = { Text(title) }
                    )
                }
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
                                    text = "Enable Notifocus Assistant in Accessibility Settings to track every app session, phone unlocks, and chat activity.",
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

                // Shared Date Range Chips on range-aware tabs
                if (selectedSubTab == 0 || selectedSubTab == 2 || selectedSubTab == 4) {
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
                }

                when (selectedSubTab) {
                    // 0: OVERVIEW (Full Digital Wellbeing)
                    0 -> {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                StatTile(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Default.PhoneAndroid,
                                    label = "Screen Time",
                                    value = DurationFormatter.format(totalScreenMs),
                                    sub = "$totalAppLaunches opens"
                                )
                                StatTile(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Default.LockOpen,
                                    label = "Unlocks",
                                    value = unlockCount.toString(),
                                    sub = selectedRange.label
                                )
                                StatTile(
                                    modifier = Modifier.weight(1f),
                                    icon = Icons.Default.Notifications,
                                    label = "Notifs",
                                    value = totalNotifsReceived.toString(),
                                    sub = "$totalNotifsCleared cleared"
                                )
                            }
                        }

                        if (hourlyUsage.isNotEmpty()) {
                            item {
                                HourlyActivityCard(hourlyUsage = hourlyUsage)
                            }
                        }

                        item {
                            Text(
                                text = "All Apps (${appUsageItems.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (appUsageItems.isEmpty()) {
                            item {
                                EmptyUsagePlaceholder(
                                    title = "Tracking starts immediately",
                                    body = "Switch between apps on your phone and every app's screen time, open count, and exact open/close timestamps will appear here."
                                )
                            }
                        } else {
                            items(items = appUsageItems, key = { it.packageName }) { item ->
                                AppUsageCard(
                                    item = item,
                                    progress = (item.totalDurationMs.toFloat() / maxAppDurationMs.toFloat()).coerceIn(0.03f, 1f)
                                )
                            }
                        }
                    }

                    // 1: APP OPEN -> CLOSE LOG
                    1 -> {
                        if (appSessions.isEmpty()) {
                            item {
                                EmptyUsagePlaceholder(
                                    title = "No app sessions logged yet",
                                    body = "Every time you open and leave any app, the exact Open → Close timestamps and duration will appear here."
                                )
                            }
                        } else {
                            items(items = appSessions, key = { it.id }) { session ->
                                AppSessionCard(
                                    session = session,
                                    openedFormatted = dateTimeFmt.format(Date(session.openedAt)),
                                    closedFormatted = timeOnlyFmt.format(Date(session.closedAt))
                                )
                            }
                        }
                    }

                    // 2: PER-CHAT SUMMARY (WhatsApp & Instagram)
                    2 -> {
                        item {
                            ChatAppFilterRow(
                                selected = selectedChatAppFilter,
                                onSelect = { selectedChatAppFilter = it }
                            )
                        }
                        item {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = "${selectedRange.label} • Chat Time",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = DurationFormatter.format(totalChatDurationMs),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                    Text(
                                        text = "across ${filteredChatUsage.size} chat${if (filteredChatUsage.size == 1) "" else "s"}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer
                                    )
                                }
                            }
                        }

                        if (filteredChatUsage.isEmpty()) {
                            item {
                                EmptyUsagePlaceholder(
                                    title = "No chat usage tracked yet",
                                    body = "Open any chat in WhatsApp or Instagram and spend a few seconds in it."
                                )
                            }
                        } else {
                            items(
                                items = filteredChatUsage,
                                key = { "${it.packageName}|${it.chatName}" }
                            ) { item ->
                                ChatUsageCard(
                                    item = item,
                                    progress = (item.totalDurationMs.toFloat() / maxChatDurationMs.toFloat()).coerceIn(0.03f, 1f),
                                    onDelete = { onDeleteChatUsage(item.packageName, item.chatName) }
                                )
                            }
                        }
                    }

                    // 3: CHAT SESSIONS + SEEN & SENT
                    3 -> {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(
                                    selected = chatLogMode == 0,
                                    onClick = { chatLogMode = 0 },
                                    label = { Text("Open → Close") }
                                )
                                FilterChip(
                                    selected = chatLogMode == 1,
                                    onClick = { chatLogMode = 1 },
                                    label = { Text("Seen & Sent") }
                                )
                            }
                        }
                        item {
                            ChatAppFilterRow(
                                selected = selectedChatAppFilter,
                                onSelect = { selectedChatAppFilter = it }
                            )
                        }

                        if (chatLogMode == 0) {
                            if (filteredChatSessions.isEmpty()) {
                                item {
                                    EmptyUsagePlaceholder(
                                        title = "No chat sessions recorded yet",
                                        body = "Every WhatsApp & Instagram chat open/close session will appear here."
                                    )
                                }
                            } else {
                                items(items = filteredChatSessions, key = { it.id }) { session ->
                                    ChatSessionCard(
                                        session = session,
                                        openedFormatted = dateTimeFmt.format(Date(session.openedAt)),
                                        closedFormatted = timeOnlyFmt.format(Date(session.closedAt)),
                                        onDelete = { onDeleteSession(session.id) }
                                    )
                                }
                            }
                        } else {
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
                                        body = "Exact timestamps when you open someone's chat or send a message appear here."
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

                    // 4: NOTIFICATIONS BY APP & UNLOCKS TIMELINE
                    4 -> {
                        item {
                            Text(
                                text = "Notifications Received ($totalNotifsReceived total • $totalNotifsCleared auto-cleared)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (notificationStats.isEmpty()) {
                            item {
                                EmptyUsagePlaceholder(
                                    title = "No notifications tracked yet",
                                    body = "Every incoming notification across all apps is counted here automatically."
                                )
                            }
                        } else {
                            val maxNotif = (notificationStats.maxOfOrNull { it.totalReceived } ?: 1).coerceAtLeast(1)
                            items(items = notificationStats, key = { it.packageName }) { stat ->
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
                                                    text = stat.appName,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (stat.totalCleared > 0) {
                                                    Text(
                                                        text = "${stat.totalCleared} auto-cleared by Notifocus",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.tertiary
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "${stat.totalReceived}",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Spacer(Modifier.height(6.dp))
                                        LinearProgressIndicator(
                                            progress = { (stat.totalReceived.toFloat() / maxNotif.toFloat()).coerceIn(0.03f, 1f) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Recent Unlocks & Screen Sessions ($unlockCount unlocks)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }

                        if (deviceEvents.isEmpty()) {
                            item {
                                EmptyUsagePlaceholder(
                                    title = "No unlock events logged yet",
                                    body = "Lock and unlock your phone to see unlock timestamps and screen-on durations here."
                                )
                            }
                        } else {
                            items(items = deviceEvents.take(50), key = { it.id }) { evt ->
                                val label = when (evt.eventType) {
                                    DeviceEventType.UNLOCK -> "Phone Unlocked"
                                    DeviceEventType.SCREEN_ON -> "Screen Turned On"
                                    DeviceEventType.SCREEN_OFF -> {
                                        if (evt.screenDurationMs > 0L) {
                                            "Screen Off (on for ${DurationFormatter.format(evt.screenDurationMs)})"
                                        } else {
                                            "Screen Turned Off"
                                        }
                                    }
                                    else -> evt.eventType
                                }
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = dateTimeFmt.format(Date(evt.timestamp)),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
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
            title = { Text("Reset all Wellbeing & Chat Usage data?") },
            text = { Text("This clears all app usage totals, open/close sessions, unlocks, notification counts, and chat timeline history.") },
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
private fun StatTile(
    modifier: Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    sub: String
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Text(
                text = sub,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun HourlyActivityCard(hourlyUsage: List<HourlyUsageBucket>) {
    val map = remember(hourlyUsage) { hourlyUsage.associate { it.hourOfDay to it.totalDurationMs } }
    val maxMs = remember(hourlyUsage) { (hourlyUsage.maxOfOrNull { it.totalDurationMs } ?: 1L).coerceAtLeast(1L) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                text = "24-Hour Usage Pattern",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                for (hour in 0..23) {
                    val ms = map[hour] ?: 0L
                    val fraction = (ms.toFloat() / maxMs.toFloat()).coerceIn(0.05f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height((56 * fraction).dp)
                            .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                            .background(
                                if (ms > 0L) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceVariant
                            )
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("12 AM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("6 AM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("12 PM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("6 PM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("11 PM", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun AppUsageCard(item: AppUsageSummary, progress: Float) {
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
                        text = item.appName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${item.totalLaunches} open${if (item.totalLaunches == 1) "" else "s"} • ${item.packageName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = DurationFormatter.format(item.totalDurationMs),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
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
private fun AppSessionCard(
    session: AppSessionEntity,
    openedFormatted: String,
    closedFormatted: String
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
                    text = session.appName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$openedFormatted → $closedFormatted",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = DurationFormatter.format(session.durationMs),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun ChatAppFilterRow(
    selected: String?,
    onSelect: (String?) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(
            selected = selected == null,
            onClick = { onSelect(null) },
            label = { Text("All Chats") }
        )
        FilterChip(
            selected = selected == "WhatsApp",
            onClick = { onSelect(if (selected == "WhatsApp") null else "WhatsApp") },
            label = { Text("WhatsApp") }
        )
        FilterChip(
            selected = selected == "Instagram",
            onClick = { onSelect(if (selected == "Instagram") null else "Instagram") },
            label = { Text("Instagram") }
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
