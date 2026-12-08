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

import android.content.SharedPreferences
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.preference.PreferenceManager

/** Stored settings for the incoming call screen-edge glow. Off by default. */
object IncomingCallEdgeLightPreferences {
    const val KEY_ENABLED = "incoming_call_edge_light_enabled"
    const val KEY_COLOR = "incoming_call_edge_light_color"
    const val DEFAULT_COLOR = "#2196F3"

    fun isEnabled(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_ENABLED, false)

    fun readColor(preferences: SharedPreferences): Color {
        val stored = preferences.getString(KEY_COLOR, null) ?: DEFAULT_COLOR
        val argb = try {
            android.graphics.Color.parseColor(stored)
        } catch (e: IllegalArgumentException) {
            android.graphics.Color.parseColor(DEFAULT_COLOR)
        }
        return Color(argb)
    }
}

/**
 * Reads a value from the default SharedPreferences and recomposes when any of [keys] changes.
 * Shared by the expressive call screens so they stay in sync with the settings screen.
 */
@Composable
internal fun <T> rememberSharedPreference(keys: Set<String>, read: (SharedPreferences) -> T): T {
    val context = LocalContext.current
    val preferences = remember(context) { PreferenceManager.getDefaultSharedPreferences(context) }
    var value by remember(preferences) { mutableStateOf(read(preferences)) }
    DisposableEffect(preferences) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == null || key in keys) value = read(prefs)
        }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        value = read(preferences)
        onDispose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return value
}

/**
 * Draws a pulsing glow along the screen edges on top of [content]. Purely visual: it does not
 * consume touches, so the answer gestures underneath keep working.
 */
@Composable
fun IncomingCallEdgeLightOverlay(
    enabled: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val transition = rememberInfiniteTransition(label = "incomingCallEdgeLight")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(animation = tween(durationMillis = 900), repeatMode = RepeatMode.Reverse),
        label = "incomingCallEdgeLightPulse",
    )
    Box(modifier.fillMaxSize()) {
        content()
        if (enabled) {
            Box(
                Modifier
                    .fillMaxSize()
                    .drawWithContent {
                        drawContent()
                        // Glow only on the left and right edges: a strong band that fades inward.
                        val band = 36.dp.toPx()
                        val strong = color.copy(alpha = pulse * 0.85f)
                        val clear = color.copy(alpha = 0f)
                        drawRect(
                            brush = Brush.horizontalGradient(listOf(strong, clear), startX = 0f, endX = band),
                            topLeft = Offset.Zero,
                            size = Size(band, size.height),
                        )
                        drawRect(
                            brush = Brush.horizontalGradient(
                                listOf(clear, strong),
                                startX = size.width - band,
                                endX = size.width,
                            ),
                            topLeft = Offset(size.width - band, 0f),
                            size = Size(band, size.height),
                        )
                    },
            )
        }
    }
}
