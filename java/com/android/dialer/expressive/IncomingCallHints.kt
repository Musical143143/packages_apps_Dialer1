/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License
 */

package com.android.dialer.expressive

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Looping 0..1 phase for the idle hints. Read it inside draw or layer lambdas, not during
 * composition, so only the drawing updates each frame.
 */
@Composable
internal fun incomingHintPhase(durationMillis: Int = 1600): State<Float> {
    val transition = rememberInfiniteTransition(label = "incoming call hint")
    return transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = durationMillis, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "incoming call hint phase"
    )
}

/** Shifts a 0..1 phase by [offset] so two items can move out of step. */
internal fun shiftedPhase(phase: Float, offset: Float): Float = (phase + offset) % 1f

/** Goes 0 -> 1 -> 0 over one cycle, so a hint bounces gently instead of jumping. */
internal fun hintBounce(phase: Float): Float = 1f - abs(2f * phase - 1f)

/** Smooth 0 -> 1 -> 0 over one cycle, for a slow breathing motion. */
internal fun hintBreathe(phase: Float): Float = (1f - cos(2f * PI.toFloat() * phase)) / 2f

/** Smooth -1 -> 1 -> -1 over one cycle, for a side-to-side nudge. */
internal fun hintSway(phase: Float): Float = sin(2f * PI.toFloat() * phase)

/** A ring that expands and fades behind a call control. Invisible while [enabled] is false. */
@Composable
internal fun IncomingCallPulseRing(
    enabled: Boolean,
    color: Color,
    size: Dp,
    modifier: Modifier = Modifier,
    phaseOffset: Float = 0f
) {
    val phase = incomingHintPhase()
    Canvas(modifier.size(size).graphicsLayer {
        val p = shiftedPhase(phase.value, phaseOffset)
        val scale = 1f + p * 0.6f
        scaleX = scale
        scaleY = scale
        alpha = if (enabled) (1f - p) * 0.45f else 0f
    }) {
        drawCircle(color = color, style = Stroke(width = 3.dp.toPx()))
    }
}

/**
 * A small chevron that nudges in the direction it points. [rotation] is the clockwise turn of an
 * up-pointing chevron, and ([dx], [dy]) is the unit direction it moves in.
 */
@Composable
internal fun IncomingCallChevron(
    rotation: Float,
    dx: Float,
    dy: Float,
    phase: State<Float>,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier.size(14.dp).graphicsLayer {
        val bounce = hintBounce(phase.value)
        rotationZ = rotation
        val travel = 4.dp.toPx() * bounce
        translationX = dx * travel
        translationY = dy * travel
        alpha = 0.35f + 0.65f * bounce
    }) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.15f, h * 0.65f)
            lineTo(w * 0.5f, h * 0.3f)
            lineTo(w * 0.85f, h * 0.65f)
        }
        drawPath(path, color, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))
    }
}

/**
 * Idle label for the default swipe handle. The decline hint sits above the circle with its arrow
 * pointing down at it; the answer hint sits below with its arrow pointing up.
 */
@Composable
internal fun IncomingCallSwipeHint(
    text: String,
    answerUp: Boolean,
    phase: State<Float>,
    modifier: Modifier = Modifier
) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (answerUp) {
            IncomingCallChevron(rotation = 0f, dx = 0f, dy = -1f, phase = phase, color = color)
            Text(text, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
        } else {
            Text(text, style = MaterialTheme.typography.labelLarge, color = color, textAlign = TextAlign.Center)
            IncomingCallChevron(rotation = 180f, dx = 0f, dy = 1f, phase = phase, color = color)
        }
    }
}

/** A light band that sweeps across a pill-shaped track, clipped to the pill. */
internal fun DrawScope.drawPillShimmer(progress: Float) {
    val path = Path().apply {
        addRoundRect(RoundRect(Rect(0f, 0f, size.width, size.height), CornerRadius(size.height / 2f)))
    }
    clipPath(path) {
        val bandWidth = size.width * 0.35f
        val x = -bandWidth + (size.width + bandWidth) * progress
        drawRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color.Transparent, Color.White.copy(alpha = .18f), Color.Transparent),
                startX = x,
                endX = x + bandWidth
            ),
            topLeft = Offset(x, 0f),
            size = Size(bandWidth, size.height)
        )
    }
}
