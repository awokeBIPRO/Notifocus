package com.notifocus.app.usage

import android.os.SystemClock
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
    private val chatUsageDao: ChatUsageDao
) {
    private data class ActiveSession(
        val chat: DetectedChat,
        var segmentStartElapsedMs: Long,
        var sessionCounted: Boolean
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
        synchronized(lock) {
            val current = activeSession
            if (current != null &&
                current.chat.packageName == chat.packageName &&
                current.chat.chatName == chat.chatName
            ) {
                return
            }

            if (current != null) {
                flushLocked(current, nowElapsed)
            }

            activeSession = ActiveSession(
                chat = chat,
                segmentStartElapsedMs = nowElapsed,
                sessionCounted = false
            )
            _activeChat.value = chat
            startCheckpointLoopLocked()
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
        synchronized(lock) {
            val current = activeSession ?: return
            flushLocked(current, nowElapsed)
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
                synchronized(lock) {
                    val current = activeSession ?: return@launch
                    flushLocked(current, nowElapsed)
                    current.segmentStartElapsedMs = nowElapsed
                }
            }
        }
    }

    private fun flushLocked(session: ActiveSession, nowElapsed: Long) {
        val deltaMs = (nowElapsed - session.segmentStartElapsedMs).coerceAtLeast(0L)
        if (deltaMs < MIN_COMMIT_MS) return

        val isNewSession = !session.sessionCounted
        session.sessionCounted = true

        val nowWall = System.currentTimeMillis()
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
        private const val CHECKPOINT_INTERVAL_MS = 30_000L
        private const val MIN_COMMIT_MS = 1_000L

        fun formatDateKey(epochMs: Long): String {
            return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(epochMs))
        }
    }
}
