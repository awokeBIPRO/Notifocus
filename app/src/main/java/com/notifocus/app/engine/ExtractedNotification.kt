package com.notifocus.app.engine

data class ExtractedNotification(
    val packageName: String,
    val titles: List<String>,
    val messages: List<String>,
    val displaySender: String,
    val displayContent: String,
    val isOngoing: Boolean,
    val isGroupSummary: Boolean
)
