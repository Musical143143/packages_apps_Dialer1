/*
 * Copyright (C) 2024-2026 Lunaris AOSP
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.dialer.expressive

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Holds the recorded picture of the page behind frosted glass. Content marked with
 * [frostedBackdropSource] is recorded into [layer] each frame, and surfaces marked with
 * [frostedBlur] read from it. Only the source is recorded, so a glass surface must not sit inside
 * the source subtree or it would read its own output.
 */
@Stable
internal class FrostedBackdrop(val layer: GraphicsLayer) {
    /** Where the source's top-left corner sits in the window root, updated during layout. */
    var originInRoot by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberFrostedBackdrop(): FrostedBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { FrostedBackdrop(layer) }
}

/** Records the modified content into the backdrop and still draws it normally. */
internal fun Modifier.frostedBackdropSource(backdrop: FrostedBackdrop): Modifier =
    this
        .onGloballyPositioned { backdrop.originInRoot = it.positionInRoot() }
        .drawWithContent {
            backdrop.layer.record { this@drawWithContent.drawContent() }
            drawLayer(backdrop.layer)
        }

/**
 * Draws a blurred copy of the recorded backdrop, clipped to [shape], behind this node's content.
 * Pre-Android 12 devices have no render-effect blur, so the glass tint is left as the only effect.
 */
internal fun Modifier.frostedBlur(
    backdrop: FrostedBackdrop,
    shape: Shape,
    radius: Dp = 20.dp,
): Modifier = composed {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return@composed this
    val blurLayer = rememberGraphicsLayer()
    var originInRoot by remember { mutableStateOf(Offset.Zero) }
    this
        .onGloballyPositioned { originInRoot = it.positionInRoot() }
        .drawWithContent {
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
