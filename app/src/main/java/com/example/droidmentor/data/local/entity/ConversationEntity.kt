package com.example.droidmentor.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.droidmentor.data.model.Conversation

/**
 * Room entity representing a chat conversation session.
 *
 * @property id Unique identifier for the conversation (auto-generated).
 * @property title Title or summary of the conversation thread.
 * @property createdAt Timestamp in milliseconds when the conversation was initiated.
 * @property updatedAt Timestamp in milliseconds of the most recent message or update.
 * @property isActive Flag indicating whether this session is currently active/open.
 */
@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val title: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val isActive: Boolean = false
)

/**
 * Converts this Room row into the domain [Conversation] used by the rest of the application.
 */
fun ConversationEntity.toDomain(): Conversation = Conversation(
    id = id,
    title = title,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isActive = isActive
)

/**
 * Converts this domain [Conversation] into the Room row that stores it.
 */
fun Conversation.toEntity(): ConversationEntity = ConversationEntity(
    id = id,
    title = title,
    createdAt = createdAt,
    updatedAt = updatedAt,
    isActive = isActive
)
