package com.example.knockknock.ml

import android.content.Context
import android.util.Log
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer

class KnockClassifier(context: Context) : AutoCloseable {

    companion object {
        private const val TAG = "KnockClassifier"
        private const val MODEL_FILE = "knock_model.onnx"
        private const val DEFAULT_THRESHOLD = 0.85f
        private const val MAX_FAILURES = 5
        private const val LOCKOUT_DURATION_MS = 30_000L
    }

    private val env: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val session: OrtSession

    var threshold: Float = DEFAULT_THRESHOLD
    var consecutiveFailures: Int = 0
        private set
    var lockoutEndTime: Long = 0L
        private set

    val isLockedOut: Boolean
        get() = System.currentTimeMillis() < lockoutEndTime

    val remainingLockoutMs: Long
        get() = (lockoutEndTime - System.currentTimeMillis()).coerceAtLeast(0)

    init {
        Log.d(TAG, "Loading model from assets/$MODEL_FILE")
        val modelBytes = context.assets.open(MODEL_FILE).use { it.readBytes() }
        Log.d(TAG, "Model size: ${modelBytes.size} bytes")
        session = env.createSession(modelBytes)
        Log.d(TAG, "Session created. Inputs: ${session.inputNames}, Outputs: ${session.outputNames}")
        Log.d(TAG, "Input info: ${session.inputInfo}")
        Log.d(TAG, "Output info: ${session.outputInfo}")
    }

    fun classify(features: FloatArray): Result {
        Log.d(TAG, "classify() features=${features.toList()} threshold=$threshold")

        if (isLockedOut) {
            Log.w(TAG, "LOCKED OUT, remaining=${remainingLockoutMs}ms")
            return Result.LockedOut(remainingLockoutMs)
        }

        val inputName = session.inputNames.first()
        Log.d(TAG, "Using input name: $inputName")

        val tensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(features),
            longArrayOf(1, 6)
        )

        val output = tensor.use {
            session.run(mapOf(inputName to it))
        }

        val confidence = output.use {
            val rawResult = it[0].value
            Log.d(TAG, "Raw output type: ${rawResult?.javaClass?.name}, value: $rawResult")
            when (rawResult) {
                is Float -> {
                    Log.d(TAG, "Output is Float: $rawResult")
                    rawResult
                }
                is FloatArray -> {
                    Log.d(TAG, "Output is FloatArray: ${rawResult.toList()}")
                    rawResult[0]
                }
                is Array<*> -> {
                    @Suppress("UNCHECKED_CAST")
                    val arr = rawResult as Array<FloatArray>
                    Log.d(TAG, "Output is Array<FloatArray>: ${arr.map { a -> a.toList() }}")
                    arr[0][0]
                }
                else -> {
                    Log.e(TAG, "Unexpected output type: ${rawResult?.javaClass?.name}")
                    0f
                }
            }
        }

        Log.i(TAG, "Confidence: $confidence (threshold: $threshold) -> ${if (confidence >= threshold) "MATCH" else "NO MATCH"}")

        return if (confidence >= threshold) {
            consecutiveFailures = 0
            Log.i(TAG, ">>> MATCH! Resetting failure count")
            Result.Match(confidence)
        } else {
            consecutiveFailures++
            Log.w(TAG, "No match. Consecutive failures: $consecutiveFailures/$MAX_FAILURES")
            if (consecutiveFailures >= MAX_FAILURES) {
                lockoutEndTime = System.currentTimeMillis() + LOCKOUT_DURATION_MS
                consecutiveFailures = 0
                Log.e(TAG, "LOCKOUT triggered for ${LOCKOUT_DURATION_MS}ms")
                Result.LockedOut(LOCKOUT_DURATION_MS)
            } else {
                Result.NoMatch(confidence, consecutiveFailures)
            }
        }
    }

    fun resetLockout() {
        Log.d(TAG, "resetLockout()")
        lockoutEndTime = 0L
        consecutiveFailures = 0
    }

    override fun close() {
        Log.d(TAG, "close()")
        session.close()
        env.close()
    }

    sealed interface Result {
        data class Match(val confidence: Float) : Result
        data class NoMatch(val confidence: Float, val attempts: Int) : Result
        data class LockedOut(val remainingMs: Long) : Result
    }
}
