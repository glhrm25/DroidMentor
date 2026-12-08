package com.example.droidmentor.ui.chat.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

/**
 * Progressively reveals [fullText] to create a smooth typewriter animation while a message is
 * streaming. Advances the visible character count approximately once per frame (16 ms),
 * dynamically scaling the step between 1 and 12 characters based on how far behind the animation
 * is, so it catches up smoothly during fast streams. It only makes sense for a message that is
 * being received: callers show finished messages directly, without this animation.
 *
 * @param fullText The complete text accumulated so far for the message.
 * @return The prefix of [fullText] currently visible on screen.
 */
@Composable
fun rememberTypewriterText(fullText: String): String {
    var shownLength by remember { mutableIntStateOf(0) }

    LaunchedEffect(fullText) {
        while (shownLength < fullText.length) {
            val behind = fullText.length - shownLength
            val step = (behind / 8).coerceIn(1, 12)
            shownLength = (shownLength + step).coerceAtMost(fullText.length)
            delay(16.milliseconds)   // about one frame
        }
    }

    return fullText.take(shownLength)
}