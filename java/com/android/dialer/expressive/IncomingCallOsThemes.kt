/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.expressive

import android.content.SharedPreferences
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

/** Stored choice for the incoming-call OS-style background. "none" keeps the default screen. */
object IncomingCallOsThemePreferences {
    const val KEY = "incoming_call_os_theme"
    const val NONE = "none"
    const val HYPEROS4 = "hyperos4"
    const val OXYGENOS17 = "oxygenos17"
    const val IOS27 = "ios27"

    fun read(preferences: SharedPreferences): String =
        preferences.getString(KEY, NONE) ?: NONE
}

/**
 * Approximate backgrounds for the three OS styles. They are gradients chosen to suggest each
 * look, not the systems' exact artwork or colours.
 */
@Composable
internal fun IncomingCallOsBackground(theme: String, modifier: Modifier = Modifier) {
    val brush = when (theme) {
        IncomingCallOsThemePreferences.HYPEROS4 -> Brush.verticalGradient(
            listOf(Color(0xFF0E3B4E), Color(0xFF1B6F7A), Color(0xFF0B1F2A)))
        IncomingCallOsThemePreferences.OXYGENOS17 -> Brush.verticalGradient(
            listOf(Color(0xFF1A1A1A), Color(0xFF2B1B10), Color(0xFF0D0D0D)))
        IncomingCallOsThemePreferences.IOS27 -> Brush.verticalGradient(
            listOf(Color(0xFF2C2C2E), Color(0xFF1C1C1E), Color(0xFF000000)))
        else -> null
    }
    if (brush != null) Box(modifier.fillMaxSize().background(brush))
}

/**
 * Applies a dark colour scheme only while an OS theme is active. Typography and shapes are passed
 * through so text sizes and corner shapes stay the same as the rest of the app.
 */
@Composable
internal fun IncomingCallOsThemeScope(enabled: Boolean, content: @Composable () -> Unit) {
    if (enabled) {
        MaterialTheme(
            colorScheme = darkColorScheme(),
            typography = MaterialTheme.typography,
            shapes = MaterialTheme.shapes,
        ) { content() }
    } else {
        content()
    }
}
