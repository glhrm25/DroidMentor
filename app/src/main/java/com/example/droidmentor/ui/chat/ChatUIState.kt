package com.example.droidmentor.ui.chat

import androidx.annotation.StringRes
import com.example.droidmentor.data.model.chat.ChatMessage

/**
 * Represents the lifecycle states of an active chat session and its response generation pipeline.
 */
sealed class ChatStatus {

    /**
     * Default resting state when no request is in progress and the user can send or edit messages.
     */
    data object Idle : ChatStatus()

    /**
     * Waiting for the initial response chunk from the AI service after a message has been sent.
     */
    data object Loading : ChatStatus()

    /**
     * Actively streaming and appending incremental response chunks from the AI service.
     */
    data object Receiving : ChatStatus()

    /**
     * Failure state indicating that sending a message, persisting data, or streaming a response failed.
     *
     * @property messageId String resource ID representing the user-facing error summary.
     * @property detailedMessage Additional diagnostic or API error details formatted into the error message.
     */
    data class Error(
        @StringRes val messageId: Int,
        val detailedMessage: String
    ): ChatStatus()
}

/**
 * Immutable UI state snapshot for the active chat screen.
 *
 * @property messages Ordered list of [ChatMessage] items currently displayed in the conversation.
 * @property status Current [ChatStatus] governing loading indicators, streaming animations, input
 * availability, and error banners.
 * @property title The chat's title or null if it wasn't created yet.
 */
data class ChatUIState(
    val messages: List<ChatMessage> = emptyList(),
    val status: ChatStatus = ChatStatus.Idle,
    val title: String? = null
)