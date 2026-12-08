package com.notifocus.app.engine

import com.notifocus.app.data.FilterRuleEntity
import com.notifocus.app.data.MatchField
import com.notifocus.app.data.MatchType

object NotificationMatcher {

    /**
     * Returns the first enabled rule matching [notification], or null if none match.
     * By default, group summary notifications are skipped; pass [allowGroupSummary] = true
     * only when checking whether an orphaned group summary can be safely dismissed.
     */
    fun findMatchingRule(
        notification: ExtractedNotification,
        rules: List<FilterRuleEntity>,
        allowGroupSummary: Boolean = false
    ): FilterRuleEntity? {
        if (notification.isGroupSummary && !allowGroupSummary) return null

        for (rule in rules) {
            if (matchesRule(notification, rule, allowGroupSummary)) {
                return rule
            }
        }
        return null
    }

    fun matchesRule(
        notification: ExtractedNotification,
        rule: FilterRuleEntity,
        allowGroupSummary: Boolean = false
    ): Boolean {
        if (!rule.enabled) return false
        if (notification.isGroupSummary && !allowGroupSummary) return false
        if (rule.ignoreOngoing && notification.isOngoing) return false

        val query = rule.matchQuery.trim()
        if (query.isEmpty()) return false

        val targetPackages = rule.packageNameSet()
        if (targetPackages.isNotEmpty() && notification.packageName !in targetPackages) {
            return false
        }

        val candidates: List<String> = when (rule.matchField) {
            MatchField.TITLE_OR_SENDER -> notification.titles
            MatchField.CONTENT -> notification.messages
            MatchField.ANY -> notification.titles + notification.messages
        }

        if (candidates.isEmpty()) return false

        return candidates.any { candidate -> matchesText(candidate, query, rule.matchType) }
    }

    internal fun matchesText(candidate: String, query: String, matchType: MatchType): Boolean {
        val text = candidate.trim()
        if (text.isEmpty()) return false
        return when (matchType) {
            MatchType.CONTAINS -> text.contains(query, ignoreCase = true)
            MatchType.EXACT -> text.equals(query, ignoreCase = true)
            MatchType.STARTS_WITH -> text.startsWith(query, ignoreCase = true)
            MatchType.REGEX -> runCatching {
                Regex(query, RegexOption.IGNORE_CASE).containsMatchIn(text)
            }.getOrDefault(false)
        }
    }
}
