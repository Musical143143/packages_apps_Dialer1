/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.expressive

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A simple hand detector that needs no model file. The camera frame is reduced to a skin mask
 * (see [PalmCallController]); this class finds the hand blob and counts fingers by sampling a
 * ring around the blob's centre. Open palm = several separate skin runs on the ring. Closed fist =
 * almost none.
 *
 * Limits: it depends on lighting and skin tone, and a face in view can be mistaken for a hand. The
 * top third of the frame is ignored to reduce that, and the controller also stops when the proximity
 * sensor says the phone is at the face.
 */
object PalmHandAnalyzer {
    const val GRID_W = 80
    const val GRID_H = 60

    private const val TOP_IGNORED_FRACTION = 0.33f
    private const val MIN_SKIN_FRACTION = 0.04f
    private const val RING_SAMPLES = 72
    private const val RING_SCALE = 1.1f
    private const val OPEN_MIN_RUNS = 4
    private const val FIST_MAX_RUNS = 1

    /** [mask] is GRID_W * GRID_H cells, row-major, true where the pixel looks like skin. */
    fun classify(mask: BooleanArray): PalmGesture {
        require(mask.size == GRID_W * GRID_H) { "mask must be ${GRID_W * GRID_H} cells" }
        val topRows = (GRID_H * TOP_IGNORED_FRACTION).toInt()
        var count = 0
        var sumX = 0L
        var sumY = 0L
        for (y in topRows until GRID_H) {
            for (x in 0 until GRID_W) {
                if (mask[y * GRID_W + x]) {
                    count++
                    sumX += x
                    sumY += y
                }
            }
        }
        if (count < GRID_W * GRID_H * MIN_SKIN_FRACTION) return PalmGesture.NONE

        val cx = sumX.toFloat() / count
        val cy = sumY.toFloat() / count
        val radius = RING_SCALE * sqrt(count / PI.toFloat())

        // Walk the upper half of a ring around the centre and count separate skin runs.
        var runs = 0
        var previousSkin = false
        for (i in 0 until RING_SAMPLES) {
            val theta = PI.toFloat() + PI.toFloat() * i / (RING_SAMPLES - 1)
            val x = (cx + radius * cos(theta)).roundToInt()
            val y = (cy + radius * sin(theta)).roundToInt()
            val skin = x in 0 until GRID_W && y in topRows until GRID_H && mask[y * GRID_W + x]
            if (skin && !previousSkin) runs++
            previousSkin = skin
        }
        return when {
            runs >= OPEN_MIN_RUNS -> PalmGesture.OPEN_PALM
            runs <= FIST_MAX_RUNS -> PalmGesture.CLOSED_FIST
            else -> PalmGesture.NONE
        }
    }
}
