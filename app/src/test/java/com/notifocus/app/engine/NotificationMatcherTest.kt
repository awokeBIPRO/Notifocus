package com.notifocus.app.engine

import com.notifocus.app.data.AppPresets
import com.notifocus.app.data.FilterRuleEntity
import com.notifocus.app.data.MatchField
import com.notifocus.app.data.MatchType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NotificationMatcherTest {

    @Test
    fun matchesSpecificPersonOnWhatsAppAndInstagramOnly() {
        val rule = FilterRuleEntity(
            id = 1L,
            name = "Alex",
            matchQuery = "Alex",
            matchField = MatchField.TITLE_OR_SENDER,
            matchType = MatchType.CONTAINS,
            packageNames = "${AppPresets.WHATSAPP},${AppPresets.INSTAGRAM}",
            enabled = true
        )

        val whatsappFromAlex = ExtractedNotification(
            packageName = AppPresets.WHATSAPP,
            titles = listOf("Alex Rivera"),
            messages = listOf("Hey are you free?"),
            displaySender = "Alex Rivera",
            displayContent = "Hey are you free?",
            isOngoing = false,
            isGroupSummary = false
        )

        val instagramFromAlex = ExtractedNotification(
            packageName = AppPresets.INSTAGRAM,
            titles = listOf("Instagram", "alex_rivera"),
            messages = listOf("alex_rivera: sent a reel"),
            displaySender = "Instagram",
            displayContent = "alex_rivera: sent a reel",
            isOngoing = false,
            isGroupSummary = false
        )

        val whatsappFromOther = ExtractedNotification(
            packageName = AppPresets.WHATSAPP,
            titles = listOf("Mom"),
            messages = listOf("Did you talk to Alex?"),
            displaySender = "Mom",
            displayContent = "Did you talk to Alex?",
            isOngoing = false,
            isGroupSummary = false
        )

        val telegramFromAlex = ExtractedNotification(
            packageName = AppPresets.TELEGRAM,
            titles = listOf("Alex Rivera"),
            messages = listOf("Yo"),
            displaySender = "Alex Rivera",
            displayContent = "Yo",
            isOngoing = false,
            isGroupSummary = false
        )

        assertEquals(rule, NotificationMatcher.findMatchingRule(whatsappFromAlex, listOf(rule)))
        assertEquals(rule, NotificationMatcher.findMatchingRule(instagramFromAlex, listOf(rule)))
        assertNull(NotificationMatcher.findMatchingRule(whatsappFromOther, listOf(rule)))
        assertNull(NotificationMatcher.findMatchingRule(telegramFromAlex, listOf(rule)))
    }

    @Test
    fun ignoresGroupSummaryNotifications() {
        val rule = FilterRuleEntity(
            id = 2L,
            name = "Any",
            matchQuery = "Alex",
            packageNames = AppPresets.WHATSAPP,
            enabled = true
        )

        val summary = ExtractedNotification(
            packageName = AppPresets.WHATSAPP,
            titles = listOf("Alex"),
            messages = listOf("2 new messages"),
            displaySender = "Alex",
            displayContent = "2 new messages",
            isOngoing = false,
            isGroupSummary = true
        )

        assertNull(NotificationMatcher.findMatchingRule(summary, listOf(rule)))
        assertEquals(
            rule,
            NotificationMatcher.findMatchingRule(summary, listOf(rule), allowGroupSummary = true)
        )
    }

    @Test
    fun respectsDisabledAndOngoingFlags() {
        val disabledRule = FilterRuleEntity(
            id = 3L,
            name = "Alex",
            matchQuery = "Alex",
            enabled = false
        )
        val enabledRule = FilterRuleEntity(
            id = 4L,
            name = "Alex",
            matchQuery = "Alex",
            enabled = true,
            ignoreOngoing = true
        )

        val ongoingCall = ExtractedNotification(
            packageName = AppPresets.WHATSAPP,
            titles = listOf("Alex"),
            messages = listOf("Ongoing voice call"),
            displaySender = "Alex",
            displayContent = "Ongoing voice call",
            isOngoing = true,
            isGroupSummary = false
        )

        assertNull(NotificationMatcher.findMatchingRule(ongoingCall, listOf(disabledRule, enabledRule)))
    }

    @Test
    fun supportsExactStartsWithAndRegexMatchTypes() {
        val exactRule = FilterRuleEntity(
            id = 5L,
            name = "Exact",
            matchQuery = "Sam",
            matchType = MatchType.EXACT
        )
        val regexRule = FilterRuleEntity(
            id = 6L,
            name = "Regex",
            matchQuery = "^promo\\s+\\d+$",
            matchField = MatchField.CONTENT,
            matchType = MatchType.REGEX
        )

        val samPartial = ExtractedNotification(
            packageName = AppPresets.WHATSAPP,
            titles = listOf("Samantha"),
            messages = listOf("hi"),
            displaySender = "Samantha",
            displayContent = "hi",
            isOngoing = false,
            isGroupSummary = false
        )
        val samExact = samPartial.copy(titles = listOf("sam"))
        val promoMsg = ExtractedNotification(
            packageName = AppPresets.MESSAGES,
            titles = listOf("Store"),
            messages = listOf("PROMO 42"),
            displaySender = "Store",
            displayContent = "PROMO 42",
            isOngoing = false,
            isGroupSummary = false
        )

        assertNull(NotificationMatcher.findMatchingRule(samPartial, listOf(exactRule)))
        assertEquals(exactRule, NotificationMatcher.findMatchingRule(samExact, listOf(exactRule)))
        assertEquals(regexRule, NotificationMatcher.findMatchingRule(promoMsg, listOf(regexRule)))
    }
}
