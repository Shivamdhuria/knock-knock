package com.example.knockknock.audio

import android.util.Log

object FeatureExtractor {

    private const val TAG = "FeatureExtractor"
    private const val FEATURE_LENGTH = 6

    fun extract(timestamps: List<Long>): FloatArray? {
        Log.d(TAG, "extract() called with ${timestamps.size} timestamps: $timestamps")

        if (timestamps.size < 3) {
            Log.w(TAG, "Rejected: only ${timestamps.size} knocks (need >= 3)")
            return null
        }

        val gaps = (1 until timestamps.size).map { i ->
            (timestamps[i] - timestamps[i - 1]).toFloat()
        }
        Log.d(TAG, "Gaps (ms): $gaps")

        val maxGap = gaps.max()
        if (maxGap == 0f) {
            Log.w(TAG, "Rejected: maxGap is 0")
            return null
        }

        val normalized = gaps.map { it / maxGap }
        Log.d(TAG, "Normalized gaps: $normalized")

        val result = FloatArray(FEATURE_LENGTH)
        for (i in 0 until FEATURE_LENGTH) {
            result[i] = if (i < normalized.size) normalized[i] else 0f
        }
        Log.i(TAG, "Features: ${result.toList()}")
        return result
    }
}
