package com.example.droidmentor.ui.chat.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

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