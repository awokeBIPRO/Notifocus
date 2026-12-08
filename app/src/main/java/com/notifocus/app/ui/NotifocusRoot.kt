package com.notifocus.app.ui

import android.content.Context
import android.os.PowerManager
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.notifocus.app.service.NotifocusListenerService
import com.notifocus.app.ui.screens.CallsScreen
import com.notifocus.app.ui.screens.LogsScreen
import com.notifocus.app.ui.screens.RulesScreen
import com.notifocus.app.ui.screens.SettingsScreen
import com.notifocus.app.ui.screens.UsageScreen
import com.notifocus.app.updater.NotifocusAutoInstallService

private enum class NavTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    RULES("rules", "Rules", Icons.Default.FilterList),
    USAGE("usage", "Usage", Icons.Default.BarChart),
    CALLS("calls", "Calls", Icons.Default.Call),
    LOGS("logs", "Logs", Icons.Default.History),
    SETTINGS("settings", "Settings", Icons.Default.Settings)
}

@Composable
fun NotifocusRoot(viewModel: MainViewModel) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasNotificationAccess by remember {
        mutableStateOf(NotifocusListenerService.isPermissionGranted(context))
    }
    var isBatteryUnrestricted by remember {
        mutableStateOf(isIgnoringBatteryOptimizations(context))
    }
    var canInstallUnknownApps by remember {
        mutableStateOf(context.packageManager.canRequestPackageInstalls())
    }
    var isAccessibilityEnabled by remember {
        mutableStateOf(NotifocusAutoInstallService.isEnabled(context))
    }

    // Re-check permissions whenever the user returns from Android Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationAccess = NotifocusListenerService.isPermissionGranted(context)
                isBatteryUnrestricted = isIgnoringBatteryOptimizations(context)
                canInstallUnknownApps = context.packageManager.canRequestPackageInstalls()
                isAccessibilityEnabled = NotifocusAutoInstallService.isEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val rules by viewModel.rules.collectAsStateWithLifecycle()
    val logs by viewModel.logs.collectAsStateWithLifecycle()
    val totalCleared by viewModel.totalCleared.collectAsStateWithLifecycle()
    val masterEnabled by viewModel.masterEnabled.collectAsStateWithLifecycle()
    val autoUpdateEnabled by viewModel.autoUpdateEnabled.collectAsStateWithLifecycle()
    val callRecordingEnabled by viewModel.callRecordingEnabled.collectAsStateWithLifecycle()
    val deviceAlias by viewModel.deviceAlias.collectAsStateWithLifecycle()
    val isConnected by viewModel.isServiceConnected.collectAsStateWithLifecycle()
    val isAccessibilityConnected by viewModel.isAccessibilityConnected.collectAsStateWithLifecycle()
    val isPushConnected by viewModel.isPushConnected.collectAsStateWithLifecycle()
    val updateStatus by viewModel.updateStatus.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val appUsageItems by viewModel.appUsageItems.collectAsStateWithLifecycle()
    val appSessions by viewModel.appSessions.collectAsStateWithLifecycle()
    val hourlyUsage by viewModel.hourlyUsage.collectAsStateWithLifecycle()
    val unlockCount by viewModel.unlockCount.collectAsStateWithLifecycle()
    val deviceEvents by viewModel.deviceEvents.collectAsStateWithLifecycle()
    val notificationStats by viewModel.notificationStats.collectAsStateWithLifecycle()
    val usageItems by viewModel.chatUsageItems.collectAsStateWithLifecycle()
    val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
    val chatActivityEvents by viewModel.chatActivityEvents.collectAsStateWithLifecycle()
    val selectedUsageRange by viewModel.selectedUsageRange.collectAsStateWithLifecycle()
    val lastChatSnapshot by viewModel.lastChatSnapshot.collectAsStateWithLifecycle()
    val lastInstallerSnapshot by viewModel.lastInstallerSnapshot.collectAsStateWithLifecycle()
    val callRecords by viewModel.callRecords.collectAsStateWithLifecycle()
    val activeCall by viewModel.activeCall.collectAsStateWithLifecycle()

    Scaffold(
        bottomBar = {
            NavigationBar {
                val navBackStackEntry by navController.currentBackStackEntryAsState()
                val currentDestination = navBackStackEntry?.destination
                NavTab.entries.forEach { tab ->
                    val selected = currentDestination?.hierarchy?.any { it.route == tab.route } == true
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            navController.navigate(tab.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            if (tab == NavTab.LOGS && totalCleared > 0) {
                                BadgedBox(
                                    badge = {
                                        Badge {
                                            Text(if (totalCleared > 99) "99+" else totalCleared.toString())
                                        }
                                    }
                                ) {
                                    Icon(tab.icon, contentDescription = tab.label)
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = NavTab.RULES.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(NavTab.RULES.route) {
                RulesScreen(
                    rules = rules,
                    totalCleared = totalCleared,
                    masterEnabled = masterEnabled,
                    hasNotificationAccess = hasNotificationAccess,
                    isBatteryUnrestricted = isBatteryUnrestricted,
                    isServiceConnected = isConnected,
                    installedApps = installedApps,
                    onMasterToggle = viewModel::setMasterEnabled,
                    onSaveRule = viewModel::saveRule,
                    onDeleteRule = viewModel::deleteRule,
                    onToggleRule = viewModel::toggleRule,
                    onRequestLoadApps = viewModel::loadInstalledApps
                )
            }
            composable(NavTab.USAGE.route) {
                UsageScreen(
                    appUsageItems = appUsageItems,
                    appSessions = appSessions,
                    hourlyUsage = hourlyUsage,
                    unlockCount = unlockCount,
                    deviceEvents = deviceEvents,
                    notificationStats = notificationStats,
                    usageItems = usageItems,
                    chatSessions = chatSessions,
                    chatActivityEvents = chatActivityEvents,
                    selectedRange = selectedUsageRange,
                    isAccessibilityEnabled = isAccessibilityEnabled || isAccessibilityConnected,
                    onSelectRange = viewModel::selectUsageRange,
                    onDeleteChatUsage = viewModel::deleteChatUsage,
                    onDeleteSession = viewModel::deleteChatSession,
                    onDeleteActivityEvent = viewModel::deleteChatActivityEvent,
                    onClearAllUsage = viewModel::clearAllUsage
                )
            }
            composable(NavTab.CALLS.route) {
                CallsScreen(
                    callRecords = callRecords,
                    activeCall = activeCall,
                    callRecordingEnabled = callRecordingEnabled,
                    onDeleteCall = viewModel::deleteCallRecord,
                    onClearAllCalls = viewModel::clearAllCallRecords
                )
            }
            composable(NavTab.LOGS.route) {
                LogsScreen(
                    logs = logs,
                    onDeleteLog = viewModel::deleteLog,
                    onClearAllLogs = viewModel::clearAllLogs,
                    onFormatExport = viewModel::formatLogsForExport
                )
            }
            composable(NavTab.SETTINGS.route) {
                SettingsScreen(
                    masterEnabled = masterEnabled,
                    autoUpdateEnabled = autoUpdateEnabled,
                    callRecordingEnabled = callRecordingEnabled,
                    deviceAlias = deviceAlias,
                    hasNotificationAccess = hasNotificationAccess,
                    isBatteryUnrestricted = isBatteryUnrestricted,
                    isServiceConnected = isConnected,
                    canInstallUnknownApps = canInstallUnknownApps,
                    isAccessibilityEnabled = isAccessibilityEnabled || isAccessibilityConnected,
                    isPushConnected = isPushConnected,
                    updateStatus = updateStatus,
                    lastChatSnapshot = lastChatSnapshot,
                    lastInstallerSnapshot = lastInstallerSnapshot,
                    onCapturePowerSnapshot = viewModel::capturePowerSnapshot,
                    onMasterToggle = viewModel::setMasterEnabled,
                    onAutoUpdateToggle = viewModel::setAutoUpdateEnabled,
                    onCallRecordingToggle = viewModel::setCallRecordingEnabled,
                    onSaveDeviceAlias = viewModel::setDeviceAlias,
                    onCheckUpdatesNow = viewModel::checkForUpdatesNow
                )
            }
        }
    }
}

private fun isIgnoringBatteryOptimizations(context: Context): Boolean {
    val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
    return pm.isIgnoringBatteryOptimizations(context.packageName)
}
