package com.example.droidmentor.ui.chat

import androidx.annotation.StringRes
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * An action the user can perform on a message (e.g. edit, copy, resend).
 *
 * @property icon The icon shown on the action's button.
 * @property labelRes The string describing the action (used for accessibility).
 * @property onClick Callback triggered when the user taps the action.
 */
data class MessageAction(
    val icon: ImageVector,
    @StringRes val labelRes: Int,
    val onClick: () -> Unit
)