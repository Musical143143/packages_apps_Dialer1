/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.expressive

import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp

/**
 * Frosted glass surface colours. They are derived from the current Material theme, so they follow
 * the app's light or dark scheme without a separate setting. The glass is a translucent tint with a
 * hairline edge. Blurring whatever sits behind a surface needs a backdrop capture, which is not
 * part of this helper.
 */
@Composable
internal fun frostedGlassContainerColor(): Color {
    val scheme = MaterialTheme.colorScheme
    return if (scheme.surface.luminance() < 0.5f) {
        // Dark: a lighter tint at lower opacity reads as frosted rather than flat black.
        // Without the layer blur the list shows through unblurred, so the tint is nearly solid.
        scheme.surfaceContainerHigh.copy(alpha = if (FROSTED_LAYER_BLUR) 0.78f else 0.95f)
    } else {
        // Light: a near-white tint at slightly higher opacity keeps text contrast high.
        scheme.surfaceContainerHigh.copy(alpha = if (FROSTED_LAYER_BLUR) 0.86f else 0.96f)
    }
}

/** Hairline edge that catches light on the top edge of glass surfaces, in both themes. */
@Composable
internal fun frostedGlassBorder(): BorderStroke {
    val scheme = MaterialTheme.colorScheme
    val isDark = scheme.surface.luminance() < 0.5f
    // A white edge disappears on the light background, so light mode uses a visible grey edge.
    val edge = if (isDark) Color.White.copy(alpha = 0.18f) else scheme.outline.copy(alpha = 0.35f)
    return BorderStroke(1.dp, edge)
}
