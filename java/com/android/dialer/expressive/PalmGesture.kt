/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.expressive

import android.content.SharedPreferences
import org.json.JSONException
import org.json.JSONObject
import kotlin.math.sqrt

/** Stored on/off switch for palm call gestures. Off by default. */
object PalmGesturePreferences {
    const val KEY_ENABLED = "palm_gesture_enabled"

    fun isEnabled(preferences: SharedPreferences): Boolean = preferences.getBoolean(KEY_ENABLED, false)
}

/** Settings for palm gestures. Serialises to the JSON shown in the preview. */
data class PalmGestureConfig(
    val enabled: Boolean = false,
    val acceptHoldMs: Long = DEFAULT_HOLD_MS,
    val rejectHoldMs: Long = DEFAULT_HOLD_MS,
    val minConfidence: Float = DEFAULT_CONFIDENCE,
) {
    fun toJson(): String = JSONObject()
        .put("enabled", enabled)
        .put("accept", JSONObject()
            .put("gesture", "open_palm")
            .put("hold_ms", acceptHoldMs.coerceIn(MIN_HOLD_MS, MAX_HOLD_MS)))
        .put("reject", JSONObject()
            .put("gesture", "closed_fist")
            .put("hold_ms", rejectHoldMs.coerceIn(MIN_HOLD_MS, MAX_HOLD_MS)))
        .put("min_confidence", minConfidence.coerceIn(0f, 1f).toDouble())
        .toString(2)

    companion object {
        const val DEFAULT_HOLD_MS = 800L
        const val MIN_HOLD_MS = 200L
        const val MAX_HOLD_MS = 5000L
        const val DEFAULT_CONFIDENCE = 0.7f

        /** Returns null when [text] is not valid JSON, so callers keep their current settings. */
        fun fromJson(text: String): PalmGestureConfig? = try {
            val json = JSONObject(text)
            PalmGestureConfig(
                enabled = json.optBoolean("enabled", false),
                acceptHoldMs = json.optJSONObject("accept")?.optLong("hold_ms", DEFAULT_HOLD_MS) ?: DEFAULT_HOLD_MS,
                rejectHoldMs = json.optJSONObject("reject")?.optLong("hold_ms", DEFAULT_HOLD_MS) ?: DEFAULT_HOLD_MS,
                minConfidence = json.optDouble("min_confidence", DEFAULT_CONFIDENCE.toDouble()).toFloat(),
            )
        } catch (e: JSONException) {
            null
        }
    }
}

enum class PalmGesture { NONE, OPEN_PALM, CLOSED_FIST }

enum class PalmAction { ACCEPT, DECLINE }

/**
 * Classifies one frame of 21 hand landmarks (MediaPipe Hands order, each as normalised x, y, z).
 * A finger counts as extended when its tip is clearly further from the wrist than its middle
 * joint. Four extended fingers means an open palm; none means a closed fist.
 */
object PalmPoseClassifier {
    private const val WRIST = 0
    private val FINGER_TIPS = intArrayOf(8, 12, 16, 20)
    private val FINGER_PIPS = intArrayOf(6, 10, 14, 18)
    private const val EXTENDED_RATIO = 1.2f

    fun classify(landmarks: List<FloatArray>): PalmGesture {
        if (landmarks.size < 21) return PalmGesture.NONE
        val wrist = landmarks[WRIST]
        var extended = 0
        for (i in FINGER_TIPS.indices) {
            val tipDistance = distance(landmarks[FINGER_TIPS[i]], wrist)
            val jointDistance = distance(landmarks[FINGER_PIPS[i]], wrist)
            if (tipDistance > jointDistance * EXTENDED_RATIO) extended++
        }
        return when (extended) {
            FINGER_TIPS.size -> PalmGesture.OPEN_PALM
            0 -> PalmGesture.CLOSED_FIST
            else -> PalmGesture.NONE
        }
    }

    /** Uses x and y only, since depth from a monocular model is less reliable. */
    private fun distance(a: FloatArray, b: FloatArray): Float {
        val dx = a[0] - b[0]
        val dy = a[1] - b[1]
        return sqrt(dx * dx + dy * dy)
    }
}

/**
 * Turns a stream of per-frame gestures into one action. An action fires once the same gesture has
 * been held for its configured time, then nothing fires again until the gesture changes.
 */
class PalmGestureHold(private val config: PalmGestureConfig) {
    private var current = PalmGesture.NONE
    private var heldSinceMs = 0L
    private var fired = false

    fun update(gesture: PalmGesture, nowMs: Long): PalmAction? {
        if (gesture != current) {
            current = gesture
            heldSinceMs = nowMs
            fired = false
            return null
        }
        if (fired) return null
        val (action, neededMs) = when (gesture) {
            PalmGesture.OPEN_PALM -> PalmAction.ACCEPT to config.acceptHoldMs
            PalmGesture.CLOSED_FIST -> PalmAction.DECLINE to config.rejectHoldMs
            PalmGesture.NONE -> return null
        }
        if (nowMs - heldSinceMs < neededMs.coerceIn(PalmGestureConfig.MIN_HOLD_MS, PalmGestureConfig.MAX_HOLD_MS)) {
            return null
        }
        fired = true
        return action
    }
}
