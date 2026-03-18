package com.example.knockknock.audio

import android.Manifest
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import androidx.annotation.RequiresPermission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface KnockEvent {
    data class KnockDetected(val timestamp: Long, val amplitude: Float) : KnockEvent
    data class SessionComplete(val timestamps: List<Long>) : KnockEvent
}

class KnockDetector(private val scope: CoroutineScope) {

    companion object {
        private const val TAG = "KnockDetector"
        private const val SAMPLE_RATE = 48_000
        private const val AMPLITUDE_THRESHOLD = 0.15f
        private const val DEBOUNCE_MS = 50L
        private const val SILENCE_TIMEOUT_MS = 2000L
    }

    private val channel = Channel<KnockEvent>(Channel.BUFFERED)
    val events: Flow<KnockEvent> = channel.receiveAsFlow()

    private var job: Job? = null

    @RequiresPermission(Manifest.permission.RECORD_AUDIO)
    fun start() {
        if (job?.isActive == true) {
            Log.d(TAG, "start() called but already running")
            return
        }

        val bufferSize = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT
        )
        Log.d(TAG, "start() bufferSize=$bufferSize sampleRate=$SAMPLE_RATE threshold=$AMPLITUDE_THRESHOLD")

        val recorder = AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_FLOAT,
            bufferSize
        )

        Log.d(TAG, "AudioRecord state=${recorder.state} (1=INITIALIZED)")

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            Log.e(TAG, "AudioRecord failed to initialize!")
            recorder.release()
            return
        }

        job = scope.launch {
            recorder.startRecording()
            Log.d(TAG, "Recording started, recordingState=${recorder.recordingState}")
            try {
                val buffer = FloatArray(bufferSize / 4)
                val timestamps = mutableListOf<Long>()
                var lastKnockTime = 0L
                var lastActivityTime = System.currentTimeMillis()
                var peakAmplitude = 0f
                var readCount = 0L

                while (isActive) {
                    val read = recorder.read(buffer, 0, buffer.size, AudioRecord.READ_BLOCKING)
                    if (read <= 0) {
                        Log.w(TAG, "read returned $read")
                        continue
                    }

                    readCount++
                    val now = System.currentTimeMillis()
                    var knockFound = false

                    // Track peak amplitude for debugging
                    var bufferPeak = 0f
                    for (i in 0 until read) {
                        val abs = kotlin.math.abs(buffer[i])
                        if (abs > bufferPeak) bufferPeak = abs
                        if (abs > AMPLITUDE_THRESHOLD) {
                            if (now - lastKnockTime > DEBOUNCE_MS) {
                                lastKnockTime = now
                                timestamps.add(now)
                                lastActivityTime = now
                                knockFound = true
                                Log.i(TAG, ">>> KNOCK #${timestamps.size} detected! amplitude=$abs timestamp=$now")
                                channel.send(KnockEvent.KnockDetected(now, abs))
                            }
                            break
                        }
                    }

                    if (bufferPeak > peakAmplitude) {
                        peakAmplitude = bufferPeak
                    }

                    // Log peak every ~2 seconds (~93 reads at 48kHz with default buffer)
                    if (readCount % 100 == 0L) {
                        Log.d(TAG, "alive: reads=$readCount peakSoFar=$peakAmplitude lastBufferPeak=$bufferPeak knocksSoFar=${timestamps.size}")
                        peakAmplitude = 0f
                    }

                    if (timestamps.isNotEmpty() && now - lastActivityTime > SILENCE_TIMEOUT_MS) {
                        Log.i(TAG, "Session complete: ${timestamps.size} knocks, timestamps=$timestamps")
                        channel.send(KnockEvent.SessionComplete(timestamps.toList()))
                        timestamps.clear()
                        lastActivityTime = now
                    }

                    if (!knockFound) {
                        delay(5)
                    }
                }
            } finally {
                Log.d(TAG, "Stopping recording")
                recorder.stop()
                recorder.release()
            }
        }
    }

    fun stop() {
        Log.d(TAG, "stop() called, job active=${job?.isActive}")
        job?.cancel()
        job = null
    }
}
