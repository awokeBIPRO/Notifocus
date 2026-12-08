package com.notifocus.app.data

import androidx.room.Entity
import androidx.room.PrimaryKey

enum class MatchField(val label: String, val description: String) {
    TITLE_OR_SENDER("Sender / Title", "Matches the person's name or notification title"),
    CONTENT("Message Content", "Matches the notification text body"),
    ANY("Sender or Content", "Matches either sender/title or message text")
}

enum class MatchType(val label: String) {
    CONTAINS("Contains"),
    EXACT("Exact match"),
    STARTS_WITH("Starts with"),
    REGEX("Regex")
}

@Entity(tableName = "filter_rules")
data class FilterRuleEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val matchQuery: String,
    val matchField: MatchField = MatchField.TITLE_OR_SENDER,
    val matchType: MatchType = MatchType.CONTAINS,
    /** Comma-separated Android package names. Empty means any app. */
    val packageNames: String = "",
    val enabled: Boolean = true,
    val ignoreOngoing: Boolean = true,
    val clearedCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
) {
    fun packageNameSet(): Set<String> =
        packageNames
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
}
