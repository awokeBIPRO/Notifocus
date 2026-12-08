package com.notifocus.app.usage

import android.os.SystemClock
import com.notifocus.app.data.ChatActivityEventDao
import com.notifocus.app.data.ChatActivityEventEntity
import com.notifocus.app.data.ChatEventType
import com.notifocus.app.data.ChatSessionDao
import com.notifocus.app.data.ChatSessionEntity
import com.notifocus.app.data.ChatUsageDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ChatUsageTracker(
    private val chatUsageDao: ChatUsageDao,
    private val chatSessionDao: ChatSessionDao,
    private val chatActivityEventDao: ChatActivityEventDao
) {
    private data class ActiveSession(
        val chat: DetectedChat,
        val openedAtWallMs: Long,
        val openedAtElapsedMs: Long,
        var segmentStartElapsedMs: Long,
        var sessionCounted: Boolean,
        @Volatile var dbSessionId: Long = -1L,
        var hadDraftText: Boolean = false,
        var lastMessageSentElapsedMs: Long = 0L
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val lock = Any()

    private var activeSession: ActiveSession? = null
    private var checkpointJob: Job? = null

    private val _activeChat = MutableStateFlow<DetectedChat?>(null)
    val activeChat: StateFlow<DetectedChat?> = _activeChat.asStateFlow()

    private val _lastSnapshot = MutableStateFlow<ChatInspectorSnapshot?>(null)
    val lastSnapshot: StateFlow<ChatInspectorSnapshot?> = _lastSnapshot.asStateFlow()

    fun updateInspectorSnapshot(snapshot: ChatInspectorSnapshot) {
        _lastSnapshot.value = snapshot
    }

    fun onChatDetected(chat: DetectedChat) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        synchronized(lock) {
            val current = activeSession
            if (current != null &&
                current.chat.packageName == chat.packageName &&
                current.chat.chatName == chat.chatName
            ) {
                // Detect message sent via keyboard Enter (composer had draft text -> cleared)
                if (current.hadDraftText && !chat.composerHasDraftText) {
                    recordMessageSentLocked(current, nowElapsed, nowWall)
                }
                current.hadDraftText = chat.composerHasDraftText
                return
            }

            if (current != null) {
                flushLocked(current, nowElapsed, nowWall, isClosing = true)
            }

            val newSession = ActiveSession(
                chat = chat,
                openedAtWallMs = nowWall,
                openedAtElapsedMs = nowElapsed,
                segmentStartElapsedMs = nowElapsed,
                sessionCounted = false,
                hadDraftText = chat.composerHasDraftText
            )
            activeSession = newSession
            _activeChat.value = chat
            startCheckpointLoopLocked()

            val dateKey = formatDateKey(nowWall)
            scope.launch {
                val id = chatSessionDao.insert(
                    ChatSessionEntity(
                        dateKey = dateKey,
                        packageName = chat.packageName,
                        appName = chat.appName,
                        chatName = chat.chatName,
                        openedAt = nowWall,
                        closedAt = nowWall,
                        durationMs = 0L
                    )
                )
                newSession.dbSessionId = id
                chatActivityEventDao.insert(
                    ChatActivityEventEntity(
                        timestamp = nowWall,
                        dateKey = dateKey,
                        packageName = chat.packageName,
                        appName = chat.appName,
                        chatName = chat.chatName,
                        eventType = ChatEventType.CHAT_OPENED
                    )
                )
            }
        }
    }

    fun onSendButtonClicked(packageName: String) {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        synchronized(lock) {
            val current = activeSession ?: return
            if (current.chat.packageName != packageName) return
            recordMessageSentLocked(current, nowElapsed, nowWall)
            current.hadDraftText = false
        }
    }

    private fun recordMessageSentLocked(
        session: ActiveSession,
        nowElapsed: Long,
        nowWall: Long
    ) {
        if (nowElapsed - session.lastMessageSentElapsedMs < SEND_DEDUP_MS) return
        session.lastMessageSentElapsedMs = nowElapsed
        val chat = session.chat
        val dateKey = formatDateKey(nowWall)
        scope.launch {
            chatActivityEventDao.insert(
                ChatActivityEventEntity(
                    timestamp = nowWall,
                    dateKey = dateKey,
                    packageName = chat.packageName,
                    appName = chat.appName,
                    chatName = chat.chatName,
                    eventType = ChatEventType.MESSAGE_SENT
                )
            )
        }
    }

    fun onNotInChat() {
        stopAndFlush()
    }

    fun onLeftChatApps() {
        stopAndFlush()
    }

    fun stopAndFlush() {
        val nowElapsed = SystemClock.elapsedRealtime()
        val nowWall = System.currentTimeMillis()
        synchronized(lock) {
            val current = activeSession ?: return
            flushLocked(current, nowElapsed, nowWall, isClosing = true)
            activeSession = null
            _activeChat.value = null
            checkpointJob?.cancel()
            checkpointJob = null
        }
    }

    private fun startCheckpointLoopLocked() {
        if (checkpointJob?.isActive == true) return
        checkpointJob = scope.launch {
            while (isActive) {
                delay(CHECKPOINT_INTERVAL_MS)
                val nowElapsed = SystemClock.elapsedRealtime()
                val nowWall = System.currentTimeMillis()
                synchronized(lock) {
                    val current = activeSession ?: return@launch
                    flushLocked(current, nowElapsed, nowWall, isClosing = false)
                    current.segmentStartElapsedMs = nowElapsed
                }
            }
        }
    }

    private fun flushLocked(
        session: ActiveSession,
        nowElapsed: Long,
        nowWall: Long,
        isClosing: Boolean
    ) {
        val deltaMs = (nowElapsed - session.segmentStartElapsedMs).coerceAtLeast(0L)
        val totalSessionDurationMs = (nowElapsed - session.openedAtElapsedMs).coerceAtLeast(0L)

        // Update exact session closedAt & duration
        val sessionId = session.dbSessionId
        if (sessionId > 0L) {
            scope.launch {
                chatSessionDao.updateSessionEnd(
                    id = sessionId,
                    closedAt = nowWall,
                    durationMs = totalSessionDurationMs
                )
            }
        } else if (isClosing && totalSessionDurationMs >= MIN_COMMIT_MS) {
            // In case the insert hasn't returned its ID yet, wait briefly then update
            scope.launch {
                delay(150L)
                val resolvedId = session.dbSessionId
                if (resolvedId > 0L) {
                    chatSessionDao.updateSessionEnd(
                        id = resolvedId,
                        closedAt = nowWall,
                        durationMs = totalSessionDurationMs
                    )
                }
            }
        }

        if (deltaMs < MIN_COMMIT_MS) return

        val isNewSession = !session.sessionCounted
        session.sessionCounted = true

        val dateKey = formatDateKey(nowWall)
        val chat = session.chat

        scope.launch {
            chatUsageDao.recordUsage(
                dateKey = dateKey,
                packageName = chat.packageName,
                appName = chat.appName,
                chatName = chat.chatName,
                deltaMs = deltaMs,
                isNewSession = isNewSession,
                now = nowWall
            )
        }
    }

    companion object {
        private const val CHECKPOINT_INTERVAL_MS = 20_000L
        private const val MIN_COMMIT_MS = 1_000L
        private const val SEND_DEDUP_MS = 1_800L

        fun formatDateKey(epochMs: Long): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
        }
    }
}
