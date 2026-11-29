package com.example.droidmentor.ui.chat.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * Progressively reveals [fullText] character by character to create a smooth typewriter animation
 * while a message is streaming.
 *
 * When [enabled] is `false` (such as for historical messages loaded from storage or after streaming
 * finishes), the full text is returned immediately without animation. When [enabled] is `true`,
 * advances the visible character count approximately once per frame (16 ms), dynamically scaling the
 * step size between 1 and 12 characters based on how far behind the animation is so it catches up
 * smoothly during fast streams.
 *
 * @param fullText The complete text accumulated so far for the message.
 * @param enabled Whether the progressive reveal animation should run.
 * @return The substring of [fullText] currently visible on screen.
 */
@Composable
fun rememberTypewriterText(fullText: String, enabled: Boolean): String {
    // Starts at the full length if not animating (e.g. old messages loaded from history)
    var shownLength by remember { mutableIntStateOf(if (enabled) 0 else fullText.length) }

    LaunchedEffect(fullText, enabled) {
        if (!enabled) {
            shownLength = fullText.length
            return@LaunchedEffect
        }
        while (shownLength < fullText.length) {
            // The further behind, the faster it types, so it never lags too much
            val behind = fullText.length - shownLength
            val step = (behind / 8).coerceIn(1, 12)
            shownLength = (shownLength + step).coerceAtMost(fullText.length)
            delay(16)   // about one frame
        }
    }

    return fullText.take(shownLength)
}