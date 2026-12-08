package com.notifocus.app.updater

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.notifocus.app.service.NotifocusListenerService
import java.io.File

class UpdateCompleteReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        AutoInstallCoordinator.disarm()
        AutoInstallCoordinator.setPendingApkPath(null)
        AutoInstallCoordinator.setStatus("Updated successfully")

        // Clean up cached APK
        runCatching {
            val updatesDir = File(context.cacheDir, "updates")
            if (updatesDir.exists()) {
                updatesDir.deleteRecursively()
            }
        }

        // Rebind notification listener right after self-update
        NotifocusListenerService.requestRebindService(context)
    }
}
