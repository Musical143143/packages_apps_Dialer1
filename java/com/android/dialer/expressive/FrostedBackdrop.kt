/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.expressive

import android.os.Build
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider

/**
 * Turns on the in-list blur that copies the list through graphics layers. It is off because those
 * nested layers overflowed the render thread's stack (SIGSEGV in RenderNode::prepareTreeImpl) on
 * the device. With it off, list cards keep the frosted tint, and the dialogs keep their window blur.
 */
internal const val FROSTED_LAYER_BLUR = false

/**
 * Holds the recorded picture of the list behind frosted glass.
 *
 * [frostedBackdropSource] records the list into [layer] in a pass where glass surfaces skip their
 * blur ([recording] is true), then draws the list normally. Glass surfaces read the recorded
 * picture in the normal pass. This is what stops a glass surface from blurring its own output.
 */
@Stable
internal class FrostedBackdrop(val layer: GraphicsLayer) {
    /** Where the source's top-left corner sits in the window root, updated during layout. */
    var originInRoot by mutableStateOf(Offset.Zero)
    /** True only while the source is being recorded. */
    var recording = false
}

/** The backdrop that glass surfaces inside a source should blur. Null outside any source. */
internal val LocalFrostedBackdrop = staticCompositionLocalOf<FrostedBackdrop?> { null }

@Composable
internal fun rememberFrostedBackdrop(): FrostedBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { FrostedBackdrop(layer) }
}

/** Records the modified content for glass surfaces, then draws it normally. */
internal fun Modifier.frostedBackdropSource(backdrop: FrostedBackdrop): Modifier =
    if (!FROSTED_LAYER_BLUR) this else this
        .onGloballyPositioned { backdrop.originInRoot = it.positionInRoot() }
        .drawWithContent {
            backdrop.recording = true
            try {
                backdrop.layer.record { this@drawWithContent.drawContent() }
            } finally {
                backdrop.recording = false
            }
            drawContent()
        }

/**
 * Draws a blurred copy of the recorded backdrop, clipped to [shape], behind this node's content.
 * Android 11 and earlier have no render-effect blur, so the glass tint is the only effect there.
 */
internal fun Modifier.frostedBlur(
    backdrop: FrostedBackdrop,
    shape: Shape,
    radius: Dp = 20.dp,
): Modifier = composed {
    if (!FROSTED_LAYER_BLUR || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@composed this
    val blurLayer = rememberGraphicsLayer()
    var originInRoot by remember { mutableStateOf(Offset.Zero) }
    this
        .onGloballyPositioned { originInRoot = it.positionInRoot() }
        .drawWithContent {
            if (backdrop.recording) {
                drawContent()
                return@drawWithContent
            }
            val radiusPx = radius.toPx()
            blurLayer.renderEffect = BlurEffect(radiusPx, radiusPx, TileMode.Clamp)
            // Shift the recorded backdrop so the point under this surface's top-left lines up.
            val offset = backdrop.originInRoot - originInRoot
            blurLayer.record {
                translate(offset.x, offset.y) { drawLayer(backdrop.layer) }
            }
            val path = Path().apply {
                when (val outline = shape.createOutline(size, layoutDirection, this@drawWithContent)) {
                    is Outline.Rectangle -> addRect(outline.rect)
                    is Outline.Rounded -> addRoundRect(outline.roundRect)
                    is Outline.Generic -> addPath(outline.path)
                }
            }
            clipPath(path) { drawLayer(blurLayer) }
            drawContent()
        }
}

/** Blurs the list behind a glass surface when that surface sits inside a source. Otherwise no-op. */
internal fun Modifier.frostedGlassBlur(shape: Shape, radius: Dp = 20.dp): Modifier = composed {
    val backdrop = LocalFrostedBackdrop.current
    if (backdrop == null) this else this.frostedBlur(backdrop, shape, radius)
}

/**
 * Blurs whatever is behind a dialog or bottom-sheet window (Android 12 and later). It draws no
 * layout of its own, so it can wrap existing dialog content without changing its size.
 */
@Composable
internal fun FrostedDialogBlur(content: @Composable () -> Unit) {
    val view = LocalView.current
    val density = LocalDensity.current
    val radiusPx = with(density) { 24.dp.roundToPx() }
    DisposableEffect(view, radiusPx) {
        val window = (view.parent as? DialogWindowProvider)?.window
        val enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && window != null
        if (enabled) {
            window!!.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            window.setBackgroundBlurRadius(radiusPx)
        }
        onDispose {
            if (enabled) {
                window!!.setBackgroundBlurRadius(0)
                window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            }
        }
    }
    content()
}
