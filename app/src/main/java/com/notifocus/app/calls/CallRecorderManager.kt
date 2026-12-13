package com.notifocus.app.calls

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaRecorder
import android.os.Build
import androidx.core.content.ContextCompat
import com.notifocus.app.data.CallSource
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecordingResult(
    val filePath: String?,
    val audioSourceLabel: String
)

class CallRecorderManager(private val context: Context) {

    private val lock = Any()
    private var recorder: MediaRecorder? = null
    private var currentFile: File? = null
    private var currentSourceLabel: String = ""

    fun isRecording(): Boolean = synchronized(lock) { recorder != null }

    fun hasAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun startRecording(sourceLabel: String, contactName: String): Boolean {
        synchronized(lock) {
            if (recorder != null) return true
            if (!hasAudioPermission()) return false

            val dir = File(context.filesDir, "call_recordings").apply { mkdirs() }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val safeContact = contactName
                .replace(Regex("[^a-zA-Z0-9._-]"), "_")
                .take(28)
                .ifBlank { "unknown" }
            val safeSource = sourceLabel
                .replace(Regex("[^a-zA-Z0-9]"), "")
                .lowercase(Locale.US)
                .ifBlank { "call" }
            val outFile = File(dir, "${safeSource}_${stamp}_${safeContact}.m4a")

            val isVoip = sourceLabel != CallSource.PHONE
            val candidates = if (isVoip) {
                buildList {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        add(MediaRecorder.AudioSource.UNPROCESSED to "UNPROCESSED (VoIP)")
                    }
                    add(MediaRecorder.AudioSource.CAMCORDER to "CAMCORDER (VoIP)")
                    add(MediaRecorder.AudioSource.MIC to "MIC (VoIP)")
                    add(MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION")
                }
            } else {
                listOf(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION to "VOICE_RECOGNITION",
                    MediaRecorder.AudioSource.VOICE_COMMUNICATION to "VOICE_COMMUNICATION",
                    MediaRecorder.AudioSource.MIC to "MIC"
                )
            }

            for ((audioSource, label) in candidates) {
                val created = tryStartWithSource(outFile, audioSource)
                if (created != null) {
                    recorder = created
                    currentFile = outFile
                    currentSourceLabel = label
                    return true
                }
            }

            runCatching { outFile.delete() }
            return false
        }
    }

    fun stopRecording(): RecordingResult {
        synchronized(lock) {
            val active = recorder ?: return RecordingResult(null, "")
            val file = currentFile
            val label = currentSourceLabel
            recorder = null
            currentFile = null
            currentSourceLabel = ""

            runCatching { active.stop() }
            runCatching { active.reset() }
            runCatching { active.release() }

            if (file != null && file.exists() && file.length() >= MIN_VALID_BYTES) {
                return RecordingResult(file.absolutePath, label)
            }
            runCatching { file?.delete() }
            return RecordingResult(null, "")
        }
    }

    private fun tryStartWithSource(outFile: File, audioSource: Int): MediaRecorder? {
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            MediaRecorder(context)
        } else {
            @Suppress("DEPRECATION")
            MediaRecorder()
        }

        return try {
            mr.setAudioSource(audioSource)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(64_000)
            mr.setAudioSamplingRate(44_100)
            mr.setOutputFile(outFile.absolutePath)
            mr.prepare()
            mr.start()
            mr
        } catch (_: Throwable) {
            runCatching { mr.reset() }
            runCatching { mr.release() }
            null
        }
    }

    companion object {
        private const val MIN_VALID_BYTES = 2_048L
    }
}
