package com.notifocus.app.usage

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import com.notifocus.app.data.AppPresets

data class DetectedChat(
    val packageName: String,
    val appName: String,
    val chatName: String,
    val composerHasDraftText: Boolean = false
)

data class ChatInspectorSnapshot(
    val timestampMs: Long,
    val packageName: String,
    val detectedChatName: String?,
    val hasComposer: Boolean,
    val nodeSummary: String
)

object ChatScreenDetector {

    val TRACKED_PACKAGES: Set<String> = setOf(
        AppPresets.WHATSAPP,
        AppPresets.WHATSAPP_BUSINESS,
        AppPresets.INSTAGRAM
    )

    private val WHATSAPP_TITLE_IDS = setOf(
        "conversation_contact_name",
        "conversation_title"
    )

    private val WHATSAPP_COMPOSER_IDS = setOf(
        "entry",
        "conversation_layout",
        "conversation_header",
        "input_layout"
    )

    private val WHATSAPP_SEND_IDS = setOf(
        "send",
        "send_button"
    )

    private val INSTAGRAM_TITLE_IDS = setOf(
        "header_title",
        "thread_title",
        "thread_header_title",
        "action_bar_title",
        "other_user_full_name_or_username",
        "title_text"
    )

    private val INSTAGRAM_COMPOSER_IDS = setOf(
        "row_thread_composer_edittext",
        "message_edit_text",
        "composer_edit_text",
        "direct_thread_composer_edittext",
        "message_composer_bar"
    )

    private val INSTAGRAM_SEND_IDS = setOf(
        "row_thread_composer_button_send",
        "row_thread_composer_send_button",
        "direct_thread_composer_send_button",
        "send_button"
    )

    private val COMPOSER_PLACEHOLDER_TEXTS = setOf(
        "message",
        "message...",
        "message…",
        "type a message",
        "send message",
        "write a message"
    )

    private val IGNORED_EXACT_LABELS = setOf(
        "whatsapp",
        "whatsapp business",
        "instagram",
        "chats",
        "updates",
        "communities",
        "calls",
        "search",
        "messages",
        "primary",
        "general",
        "requests",
        "online",
        "typing...",
        "typing…",
        "recording audio...",
        "recording audio…",
        "active now",
        "active today",
        "tap here for contact info",
        "tap here for group info",
        "message",
        "message...",
        "message…",
        "send message",
        "reels",
        "home",
        "explore",
        "profile",
        "notes",
        "your note",
        "meta ai",
        "ask meta ai or search"
    )

    private val IGNORED_PREFIXES = listOf(
        "last seen",
        "active ",
        "typing",
        "recording ",
        "tap here for",
        "message ",
        "reply to ",
        "seen ",
        "sent "
    )

    fun detect(
        packageName: String,
        root: AccessibilityNodeInfo
    ): Pair<DetectedChat?, ChatInspectorSnapshot> {
        val isWhatsApp = packageName == AppPresets.WHATSAPP || packageName == AppPresets.WHATSAPP_BUSINESS
        val isInstagram = packageName == AppPresets.INSTAGRAM

        val rootBounds = Rect()
        root.getBoundsInScreen(rootBounds)
        val screenHeight = rootBounds.height().coerceAtLeast(1000)
        val headerMaxBottom = (screenHeight * 0.20f).toInt().coerceAtLeast(220)

        var hasComposer = false
        var composerHasDraft = false
        var matchedTitleById: String? = null
        val topHeaderCandidates = ArrayList<Pair<Int, String>>()
        val debugLines = ArrayList<String>(24)

        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0

        while (queue.isNotEmpty() && visited < 260) {
            val node = queue.removeFirst()
            visited++

            val resIdFull = node.viewIdResourceName.orEmpty()
            val resIdShort = resIdFull.substringAfter(":id/", "")
            val className = node.className?.toString().orEmpty()
            val text = node.text?.toString()?.trim().orEmpty()
            val hint = node.hintText?.toString()?.trim().orEmpty()
            val bounds = Rect()
            node.getBoundsInScreen(bounds)

            // Detect message composer input box (proves we are inside an actual chat conversation)
            if (isWhatsApp) {
                if (resIdShort in WHATSAPP_COMPOSER_IDS) {
                    hasComposer = true
                    if (resIdShort == "entry" || className.endsWith("EditText")) {
                        if (isRealDraftText(text, hint)) {
                            composerHasDraft = true
                        }
                    }
                }
            } else if (isInstagram) {
                if (resIdShort in INSTAGRAM_COMPOSER_IDS) {
                    hasComposer = true
                    if (className.endsWith("EditText") && isRealDraftText(text, hint)) {
                        composerHasDraft = true
                    }
                } else if (className.endsWith("EditText")) {
                    val lowerHint = hint.lowercase()
                    val lowerText = text.lowercase()
                    if (lowerHint.contains("message") || lowerText.contains("message")) {
                        hasComposer = true
                        if (isRealDraftText(text, hint)) {
                            composerHasDraft = true
                        }
                    }
                }
            }

            // Detect title by known resource ID
            if (matchedTitleById == null && text.isNotEmpty()) {
                if (isWhatsApp && resIdShort in WHATSAPP_TITLE_IDS) {
                    matchedTitleById = text
                } else if (isInstagram && resIdShort in INSTAGRAM_TITLE_IDS && bounds.top < headerMaxBottom) {
                    if (isValidChatNameCandidate(text)) {
                        matchedTitleById = text
                    }
                }
            }

            // Collect top-header TextView fallback candidates
            if (className.endsWith("TextView") &&
                text.isNotEmpty() &&
                bounds.top in 0 until headerMaxBottom &&
                bounds.bottom <= headerMaxBottom + 80
            ) {
                if (isValidChatNameCandidate(text)) {
                    topHeaderCandidates.add(bounds.top to text)
                }
            }

            // Capture lightweight diagnostic lines (only IDs & top-bar/input metadata, never chat messages)
            if (debugLines.size < 22 && (resIdShort.isNotEmpty() || bounds.top < headerMaxBottom || className.endsWith("EditText"))) {
                val labelPreview = if (bounds.top < headerMaxBottom || className.endsWith("EditText")) {
                    text.take(28)
                } else {
                    ""
                }
                if (resIdShort.isNotEmpty() || labelPreview.isNotEmpty() || hint.isNotEmpty()) {
                    debugLines.add(
                        "${className.substringAfterLast('.')} id=$resIdShort top=${bounds.top} text=\"$labelPreview\" hint=\"${hint.take(20)}\""
                    )
                }
            }

            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { queue.add(it) }
            }
        }

        val resolvedName = when {
            isWhatsApp && (hasComposer || matchedTitleById != null) -> {
                matchedTitleById ?: topHeaderCandidates.minByOrNull { it.first }?.second
            }
            isInstagram && hasComposer -> {
                matchedTitleById ?: topHeaderCandidates.minByOrNull { it.first }?.second
            }
            else -> null
        }

        val appName = AppPresets.knownLabel(packageName) ?: packageName
        val detected = resolvedName?.takeIf { it.isNotBlank() }?.let {
            DetectedChat(
                packageName = packageName,
                appName = appName,
                chatName = it,
                composerHasDraftText = composerHasDraft
            )
        }

        val snapshot = ChatInspectorSnapshot(
            timestampMs = System.currentTimeMillis(),
            packageName = packageName,
            detectedChatName = detected?.chatName,
            hasComposer = hasComposer,
            nodeSummary = debugLines.joinToString("\n")
        )

        return detected to snapshot
    }

    fun isSendButtonClick(
        packageName: String,
        sourceNode: AccessibilityNodeInfo?,
        eventText: List<CharSequence>?,
        contentDescription: CharSequence?
    ): Boolean {
        val resIdShort = sourceNode?.viewIdResourceName.orEmpty().substringAfter(":id/", "")
        val nodeText = sourceNode?.text?.toString()?.trim().orEmpty()
        val nodeDesc = sourceNode?.contentDescription?.toString()?.trim().orEmpty()
        val evtDesc = contentDescription?.toString()?.trim().orEmpty()
        val evtText = eventText?.firstOrNull()?.toString()?.trim().orEmpty()

        return isSendButtonMatch(
            packageName = packageName,
            resIdShort = resIdShort,
            text = nodeText.ifEmpty { evtText },
            contentDescription = nodeDesc.ifEmpty { evtDesc }
        )
    }

    internal fun isSendButtonMatch(
        packageName: String,
        resIdShort: String,
        text: String,
        contentDescription: String
    ): Boolean {
        val isWhatsApp = packageName == AppPresets.WHATSAPP || packageName == AppPresets.WHATSAPP_BUSINESS
        val isInstagram = packageName == AppPresets.INSTAGRAM
        if (!isWhatsApp && !isInstagram) return false

        if (isWhatsApp && resIdShort in WHATSAPP_SEND_IDS) return true
        if (isInstagram && resIdShort in INSTAGRAM_SEND_IDS) return true

        val lowerText = text.trim().lowercase()
        val lowerDesc = contentDescription.trim().lowercase()
        return lowerText == "send" || lowerDesc == "send" || lowerDesc == "send message"
    }

    internal fun isRealDraftText(text: String, hint: String): Boolean {
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return false
        if (hint.isNotEmpty() && cleaned.equals(hint.trim(), ignoreCase = true)) return false
        if (cleaned.lowercase() in COMPOSER_PLACEHOLDER_TEXTS) return false
        return true
    }

    internal fun isValidChatNameCandidate(raw: String): Boolean {
        val cleaned = raw.trim()
        if (cleaned.length < 2 || cleaned.length > 64) return false
        if (cleaned.contains('\n')) return false

        val lower = cleaned.lowercase()
        if (lower in IGNORED_EXACT_LABELS) return false
        if (IGNORED_PREFIXES.any { lower.startsWith(it) }) return false

        // Ignore pure timestamps or unread counters like "12:30", "3:05 PM", "99+"
        if (Regex("^\\d{1,2}:\\d{2}(\\s*[ap]m)?$").matches(lower)) return false
        if (Regex("^\\d+\\+?$").matches(lower)) return false

        return true
    }
}
