package com.example.droidmentor.data

import com.example.droidmentor.data.local.entity.ConversationEntity
import com.example.droidmentor.data.local.entity.toDomain
import com.example.droidmentor.data.local.entity.toEntity
import com.example.droidmentor.data.model.Conversation
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Unit tests for the conversion between the Room entity and the domain model of a conversation.
 */
class ConversationModelTest {

    @Test
    fun `toDomain keeps every field of the entity`() {
        // Arrange
        val now = 1700000000000L
        val entity = ConversationEntity(
            id = 42L,
            title = "Test Conversation",
            createdAt = now,
            updatedAt = now + 5000L,
            isActive = true
        )

        // Act
        val domain = entity.toDomain()

        // Assert
        assertEquals(Conversation(42L, "Test Conversation", now, now + 5000L, isActive = true), domain)
    }

    @Test
    fun `toEntity followed by toDomain gives back the same conversation`() {
        // Arrange
        val conversation = Conversation(
            id = 7L,
            title = "Round trip",
            createdAt = 1L,
            updatedAt = 2L,
            isActive = false
        )

        // Act
        val result = conversation.toEntity().toDomain()

        // Assert
        assertEquals(conversation, result)
    }
}
