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
import android.media.AudioManager
import android.media.ToneGenerator
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.dialer.R

/** Stored settings for the emoji reaction bar shown during active calls. Off by default. */
object EmojiReactionPreferences {
    const val KEY_ENABLED = "emoji_reactions_enabled"

    fun isEnabled(preferences: SharedPreferences): Boolean =
        preferences.getBoolean(KEY_ENABLED, false)
}

/** How long each emoji tone plays. 150 ms was too short to hear reliably. */
private const val EMOJI_TONE_MS = 300

/** One emoji button. Each emoji plays its own tone so the sound matches the emoji. */
internal data class EmojiReaction(
    val emoji: String,
    val toneType: Int,
    val labelRes: Int,
)

internal val EmojiReactions = listOf(
    EmojiReaction("👍", ToneGenerator.TONE_PROP_ACK, R.string.emoji_reaction_thumbs_up),
    EmojiReaction("👎", ToneGenerator.TONE_PROP_NACK, R.string.emoji_reaction_thumbs_down),
    EmojiReaction("😂", ToneGenerator.TONE_PROP_BEEP, R.string.emoji_reaction_laughing),
    EmojiReaction("😮", ToneGenerator.TONE_PROP_PROMPT, R.string.emoji_reaction_surprised),
    EmojiReaction("🎉", ToneGenerator.TONE_CDMA_CONFIRM, R.string.emoji_reaction_celebrate),
)

/**
 * A row of emoji buttons. Tapping one plays its sound through the notification stream, so the
 * sound is only heard on this device and never sent to the other caller.
 */
@Composable
internal fun EmojiReactionBar(modifier: Modifier = Modifier) {
    // Creating a ToneGenerator can fail on some devices; in that case the buttons stay silent.
    val generator = remember {
        runCatching { ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80) }.getOrNull()
    }
    DisposableEffect(generator) {
        onDispose { generator?.release() }
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(28.dp),
        color = frostedGlassContainerColor(),
        border = frostedGlassBorder(),
    ) {
    Row(Modifier.padding(horizontal = 10.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        EmojiReactions.forEach { reaction ->
            val label = stringResource(reaction.labelRes)
            FilledTonalButton(
                onClick = {
                    // Stop any tone still playing so a quick second tap is not dropped, then play this one.
                    generator?.stopTone()
                    generator?.startTone(reaction.toneType, EMOJI_TONE_MS)
                },
                modifier = Modifier.semantics { contentDescription = label },
            ) {
                Text(reaction.emoji, fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurface)
            }
        }
    }
    }
}
