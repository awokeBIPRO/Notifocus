package com.notifocus.app.updater

import org.json.JSONObject

data class UpdatePushPayload(
    val versionCode: Int,
    val versionName: String,
    val apkUrl: String,
    val debugApkUrl: String = "",
    val targets: List<String> = listOf("all"),
    val force: Boolean = false
) {
    fun matchesDevice(deviceAlias: String): Boolean {
        if (targets.isEmpty()) return true
        val normalizedDevice = deviceAlias.trim()
        return targets.any { target ->
            val t = target.trim()
            t.equals("all", ignoreCase = true) ||
                t == "*" ||
                (normalizedDevice.isNotEmpty() && t.equals(normalizedDevice, ignoreCase = true))
        }
    }

    fun resolveApkUrl(isDebugBuild: Boolean): String {
        return if (isDebugBuild && debugApkUrl.isNotBlank()) debugApkUrl else apkUrl
    }

    companion object {
        fun parse(jsonText: String): UpdatePushPayload? {
            return runCatching {
                val obj = JSONObject(jsonText)
                val versionCode = obj.optInt("versionCode", -1)
                val versionName = obj.optString("versionName", "").trim()
                val apkUrl = obj.optString("apkUrl", "").trim()
                val debugApkUrl = obj.optString("debugApkUrl", "").trim()
                val force = obj.optBoolean("force", false)

                if (versionCode <= 0 || apkUrl.isBlank()) return null

                val targetsList = mutableListOf<String>()
                val targetsArray = obj.optJSONArray("targets")
                if (targetsArray != null) {
                    for (i in 0 until targetsArray.length()) {
                        val item = targetsArray.optString(i).trim()
                        if (item.isNotEmpty()) targetsList.add(item)
                    }
                } else {
                    val targetsStr = obj.optString("targets", "all")
                    targetsStr.split(",")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                        .forEach { targetsList.add(it) }
                }

                UpdatePushPayload(
                    versionCode = versionCode,
                    versionName = versionName.ifBlank { versionCode.toString() },
                    apkUrl = apkUrl,
                    debugApkUrl = debugApkUrl,
                    targets = targetsList.ifEmpty { listOf("all") },
                    force = force
                )
            }.getOrNull()
        }
    }
}
