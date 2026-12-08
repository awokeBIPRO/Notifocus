package com.notifocus.app.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import android.provider.CallLog
import android.provider.ContactsContract
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.notifocus.app.data.CallDirection
import com.notifocus.app.data.CallRecordDao
import com.notifocus.app.data.CallRecordEntity
import com.notifocus.app.data.CallSource
import com.notifocus.app.data.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ActiveCallInfo(
    val source: String,
    val direction: String,
    val contactName: String,
    val isRecording: Boolean
)

class CallTrackerManager(
    private val context: Context,
    private val callRecordDao: CallRecordDao,
    private val settings: SettingsRepository
) {
    private data class TrackedCall(
        val key: String,
        val source: String,
        var direction: String,
        var contactName: String,
        var phoneNumber: String,
        val startedAtWallMs: Long,
        var answeredAtWallMs: Long = 0L,
        var answeredAtElapsedMs: Long = 0L,
        var isRecording: Boolean = false
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recorder = CallRecorderManager(context)
    private val lock = Any()

    @Volatile
    private var recordingEnabledCached: Boolean = true

    private var activeCallSession: TrackedCall? = null
    private var lastTelephonyState: Int = TelephonyManager.CALL_STATE_IDLE

    private val _activeCall = MutableStateFlow<ActiveCallInfo?>(null)
    val activeCall: StateFlow<ActiveCallInfo?> = _activeCall.asStateFlow()

    init {
        scope.launch {
            settings.callRecordingEnabled.collect { enabled ->
                recordingEnabledCached = enabled
            }
        }
    }

    fun onPhoneCallStateChanged(state: Int, incomingNumber: String?) {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        synchronized(lock) {
            if (state == lastTelephonyState && state != TelephonyManager.CALL_STATE_RINGING) {
                return
            }
            val previousState = lastTelephonyState
            lastTelephonyState = state

            when (state) {
                TelephonyManager.CALL_STATE_RINGING -> {
                    val number = incomingNumber?.trim().orEmpty()
                    val name = resolveContactName(number).ifBlank { number.ifBlank { "Incoming Call" } }
                    val existing = activeCallSession
                    if (existing != null && existing.key == PHONE_KEY) {
                        if (number.isNotEmpty() && existing.phoneNumber.isEmpty()) {
                            existing.phoneNumber = number
                            existing.contactName = name
                        }
                    } else {
                        activeCallSession = TrackedCall(
                            key = PHONE_KEY,
                            source = CallSource.PHONE,
                            direction = CallDirection.INCOMING,
                            contactName = name,
                            phoneNumber = number,
                            startedAtWallMs = nowWall
                        )
                    }
                    publishActiveCallLocked()
                }

                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    val existing = activeCallSession
                    val call = if (existing != null && existing.key == PHONE_KEY) {
                        existing
                    } else {
                        val number = incomingNumber?.trim().orEmpty()
                        val name = resolveContactName(number).ifBlank { number.ifBlank { "Outgoing Call" } }
                        TrackedCall(
                            key = PHONE_KEY,
                            source = CallSource.PHONE,
                            direction = if (previousState == TelephonyManager.CALL_STATE_RINGING) {
                                CallDirection.INCOMING
                            } else {
                                CallDirection.OUTGOING
                            },
                            contactName = name,
                            phoneNumber = number,
                            startedAtWallMs = nowWall
                        ).also { activeCallSession = it }
                    }

                    if (call.answeredAtWallMs == 0L) {
                        call.answeredAtWallMs = nowWall
                        call.answeredAtElapsedMs = nowElapsed
                    }
                    if (recordingEnabledCached && !call.isRecording) {
                        call.isRecording = recorder.startRecording(call.source, call.contactName)
                    }
                    publishActiveCallLocked()
                }

                TelephonyManager.CALL_STATE_IDLE -> {
                    val finished = activeCallSession ?: return
                    if (finished.key != PHONE_KEY) return
                    activeCallSession = null
                    _activeCall.value = null

                    val recResult = if (finished.isRecording) recorder.stopRecording() else RecordingResult(null, "")
                    val durationMs = if (finished.answeredAtElapsedMs > 0L) {
                        (nowElapsed - finished.answeredAtElapsedMs).coerceAtLeast(0L)
                    } else {
                        0L
                    }

                    scope.launch {
                        // Give Android CallLog ~600ms to commit the call so we can enrich unknown numbers/names
                        var finalNumber = finished.phoneNumber
                        var finalName = finished.contactName
                        if (finalNumber.isBlank() || finalName == "Incoming Call" || finalName == "Outgoing Call") {
                            delay(700L)
                            val recent = queryMostRecentCallLog(finished.startedAtWallMs - 15_000L)
                            if (recent != null) {
                                if (finalNumber.isBlank()) finalNumber = recent.first
                                if (recent.second.isNotBlank()) {
                                    finalName = recent.second
                                } else if (finalNumber.isNotBlank()) {
                                    finalName = resolveContactName(finalNumber).ifBlank { finalNumber }
                                }
                            }
                        }

                        callRecordDao.insert(
                            CallRecordEntity(
                                source = finished.source,
                                direction = finished.direction,
                                contactName = finalName.ifBlank { "Phone Call" },
                                phoneNumber = finalNumber,
                                startedAt = finished.startedAtWallMs,
                                answeredAt = finished.answeredAtWallMs,
                                endedAt = nowWall,
                                durationMs = durationMs,
                                recordingPath = recResult.filePath,
                                recordingSource = recResult.audioSourceLabel
                            )
                        )
                    }
                }
            }
        }
    }

    fun onVoipNotificationPosted(notificationKey: String, signal: VoipCallSignal) {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        synchronized(lock) {
            val existing = activeCallSession
            val call = if (existing != null && existing.source == signal.source) {
                if (signal.callerName != "Unknown" && existing.contactName == "Unknown") {
                    existing.contactName = signal.callerName
                }
                if (existing.direction == CallDirection.UNKNOWN && signal.direction != CallDirection.UNKNOWN) {
                    existing.direction = signal.direction
                }
                existing
            } else {
                // If another call was active, don't clobber an active phone call
                if (existing != null && existing.key == PHONE_KEY) return
                TrackedCall(
                    key = notificationKey,
                    source = signal.source,
                    direction = signal.direction,
                    contactName = signal.callerName,
                    phoneNumber = "",
                    startedAtWallMs = nowWall
                ).also { activeCallSession = it }
            }

            if (signal.state == VoipCallNotificationState.ONGOING_ACTIVE) {
                if (call.answeredAtWallMs == 0L) {
                    call.answeredAtWallMs = nowWall
                    call.answeredAtElapsedMs = nowElapsed
                }
                if (recordingEnabledCached && !call.isRecording) {
                    call.isRecording = recorder.startRecording(call.source, call.contactName)
                }
            }
            publishActiveCallLocked()
        }
    }

    fun onVoipNotificationRemoved(notificationKey: String, packageName: String) {
        val nowWall = System.currentTimeMillis()
        val nowElapsed = SystemClock.elapsedRealtime()
        synchronized(lock) {
            val finished = activeCallSession ?: return
            val matchesKey = finished.key == notificationKey
            val matchesSource = (packageName == "com.whatsapp" && finished.source == CallSource.WHATSAPP) ||
                (packageName == "com.whatsapp.w4b" && finished.source == CallSource.WHATSAPP_BUSINESS) ||
                (packageName == "com.instagram.android" && finished.source == CallSource.INSTAGRAM)
            if (!matchesKey && !matchesSource) return

            activeCallSession = null
            _activeCall.value = null

            val recResult = if (finished.isRecording) recorder.stopRecording() else RecordingResult(null, "")
            val durationMs = if (finished.answeredAtElapsedMs > 0L) {
                (nowElapsed - finished.answeredAtElapsedMs).coerceAtLeast(0L)
            } else {
                0L
            }

            // Skip fleeting 0s notification flickers unless it was answered or had a recording
            if (durationMs < 1_000L && finished.answeredAtWallMs == 0L && recResult.filePath == null) {
                return
            }

            scope.launch {
                callRecordDao.insert(
                    CallRecordEntity(
                        source = finished.source,
                        direction = finished.direction,
                        contactName = finished.contactName.ifBlank { "${finished.source} Call" },
                        phoneNumber = "",
                        startedAt = finished.startedAtWallMs,
                        answeredAt = finished.answeredAtWallMs,
                        endedAt = nowWall,
                        durationMs = durationMs,
                        recordingPath = recResult.filePath,
                        recordingSource = recResult.audioSourceLabel
                    )
                )
            }
        }
    }

    private fun publishActiveCallLocked() {
        val c = activeCallSession
        _activeCall.value = c?.let {
            ActiveCallInfo(
                source = it.source,
                direction = it.direction,
                contactName = it.contactName,
                isRecording = it.isRecording
            )
        }
    }

    private fun resolveContactName(phoneNumber: String): String {
        if (phoneNumber.isBlank()) return ""
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return ""

        return runCatching {
            val uri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(phoneNumber)
            )
            context.contentResolver.query(
                uri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0).orEmpty() else ""
            }.orEmpty()
        }.getOrDefault("")
    }

    private fun queryMostRecentCallLog(minDateMs: Long): Pair<String, String>? {
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALL_LOG
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPerm) return null

        return runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE),
                "${CallLog.Calls.DATE} >= ?",
                arrayOf(minDateMs.toString()),
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val num = cursor.getString(0).orEmpty()
                    val cachedName = cursor.getString(1).orEmpty()
                    num to cachedName
                } else {
                    null
                }
            }
        }.getOrNull()
    }

    companion object {
        private const val PHONE_KEY = "PHONE_CALL"
    }
}
