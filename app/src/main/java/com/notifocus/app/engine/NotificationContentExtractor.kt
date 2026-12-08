package com.notifocus.app.engine

import android.app.Notification
import android.app.Person
import android.os.Build
import android.os.Bundle
import android.service.notification.StatusBarNotification

object NotificationContentExtractor {

    fun extract(sbn: StatusBarNotification): ExtractedNotification {
        val notification = sbn.notification
        val extras = notification.extras ?: Bundle.EMPTY

        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isOngoing = sbn.isOngoing || (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0

        val titles = LinkedHashSet<String>()
        val messages = LinkedHashSet<String>()

        fun addTitle(value: CharSequence?) {
            val cleaned = value?.toString()?.trim().orEmpty()
            if (cleaned.isNotEmpty()) titles.add(cleaned)
        }

        fun addMessage(value: CharSequence?) {
            val cleaned = value?.toString()?.trim().orEmpty()
            if (cleaned.isNotEmpty()) messages.add(cleaned)
        }

        val primaryTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigTitle = extras.getCharSequence(Notification.EXTRA_TITLE_BIG)?.toString()?.trim().orEmpty()
        val conversationTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()?.trim().orEmpty()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()?.trim().orEmpty()

        addTitle(primaryTitle)
        addTitle(bigTitle)
        addTitle(conversationTitle)
        addTitle(subText)

        // Extract MessagingStyle messages (used heavily by WhatsApp & Instagram)
        val messagingEntries = extractMessagingStyleEntries(extras)
        for ((sender, text) in messagingEntries) {
            addTitle(sender)
            addMessage(text)
        }

        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim().orEmpty()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        addMessage(bigText)
        addMessage(normalText)

        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
        if (textLines != null) {
            for (line in textLines) {
                addMessage(line)
            }
        }

        // Some apps (e.g., Instagram) put "username: message" inside EXTRA_TEXT while EXTRA_TITLE is "Instagram".
        // Extract the leading sender prefix before ": " as a candidate title for accurate sender matching.
        for (msg in messages.toList()) {
            val colonIdx = msg.indexOf(": ")
            if (colonIdx in 1..60) {
                val prefix = msg.substring(0, colonIdx).trim()
                if (prefix.isNotEmpty() && !prefix.contains('\n')) {
                    titles.add(prefix)
                }
            }
        }

        val displaySender = when {
            primaryTitle.isNotEmpty() -> primaryTitle
            messagingEntries.isNotEmpty() && messagingEntries.last().first.isNotEmpty() ->
                messagingEntries.last().first
            conversationTitle.isNotEmpty() -> conversationTitle
            titles.isNotEmpty() -> titles.first()
            else -> "(No title)"
        }

        val displayContent = when {
            messagingEntries.isNotEmpty() -> {
                messagingEntries
                    .mapNotNull { (sender, text) ->
                        when {
                            text.isBlank() -> null
                            sender.isNotBlank() && sender != displaySender -> "$sender: $text"
                            else -> text
                        }
                    }
                    .distinct()
                    .joinToString("\n")
                    .ifBlank { bigText.ifBlank { normalText } }
            }
            bigText.isNotEmpty() -> bigText
            normalText.isNotEmpty() -> normalText
            messages.isNotEmpty() -> messages.joinToString("\n")
            else -> "(Empty notification)"
        }

        return ExtractedNotification(
            packageName = sbn.packageName.orEmpty(),
            titles = titles.toList(),
            messages = messages.toList(),
            displaySender = displaySender,
            displayContent = displayContent,
            isOngoing = isOngoing,
            isGroupSummary = isGroupSummary
        )
    }

    @Suppress("DEPRECATION")
    private fun extractMessagingStyleEntries(extras: Bundle): List<Pair<String, String>> {
        val rawMessages = extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return emptyList()
        val result = ArrayList<Pair<String, String>>(rawMessages.size)
        for (item in rawMessages) {
            val bundle = item as? Bundle ?: continue
            val text = bundle.getCharSequence("text")?.toString()?.trim().orEmpty()
            var sender = bundle.getCharSequence("sender")?.toString()?.trim().orEmpty()
            if (sender.isEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val person = bundle.getParcelable<Person>("sender_person")
                sender = person?.name?.toString()?.trim().orEmpty()
            }
            if (sender.isNotEmpty() || text.isNotEmpty()) {
                result.add(sender to text)
            }
        }
        return result
    }
}
