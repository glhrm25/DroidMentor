package com.example.droidmentor.data.model

/**
 * Domain model representing a conversation session, as seen by the rest of the application.
 * It does not depend on how conversations are stored (see
 * [com.example.droidmentor.data.local.entity.ConversationEntity] for the Room representation).
 *
 * @property id The unique identifier of the conversation.
 * @property title The title or preview subject of the conversation.
 * @property createdAt Timestamp in milliseconds when the conversation was initiated.
 * @property updatedAt Timestamp in milliseconds when the conversation was last updated.
 * @property isActive Whether this is the session to resume if the app is terminated.
 */
data class Conversation(
    val id: Long,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val isActive: Boolean = false
)
