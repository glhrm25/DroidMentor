package com.example.droidmentor.data.repository

import com.example.droidmentor.data.model.Conversation
import com.example.droidmentor.data.local.entity.MessageEntity
import com.example.droidmentor.data.local.entity.toChatMessage
import com.example.droidmentor.data.model.chat.ChatMessage
import com.example.droidmentor.data.model.ConversationSnapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

/**
 * In-memory [ConversationRepository] for tests and previews.
 * Mimics the Room implementation, including the cascading removal of messages.
 */
class FakeConversationRepository : ConversationRepository {

    private val conversations = MutableStateFlow<List<Conversation>>(emptyList())
    private val messages = MutableStateFlow<List<MessageEntity>>(emptyList())
    private var nextConversationId = 1L
    private var nextMessageId = 1L

    override val allConversations: Flow<List<Conversation>> =
        conversations.map { list -> list.sortedByDescending { it.updatedAt } }

    override suspend fun getConversationById(id: Long): Conversation? =
        conversations.value.firstOrNull { it.id == id }

    override suspend fun getActiveConversation(): Conversation? =
        conversations.value.firstOrNull { it.isActive }

    override suspend fun createConversation(title: String): Long {
        clearActiveConversation()
        val now = System.currentTimeMillis()
        val conversation = Conversation(
            id = nextConversationId++,
            title = title,
            createdAt = now,
            updatedAt = now,
            isActive = true
        )
        conversations.value = conversations.value + conversation
        return conversation.id
    }

    private suspend fun updateConversation(conversation: Conversation) {
        conversations.value =
            conversations.value.map { if (it.id == conversation.id) conversation else it }
    }

    override suspend fun deleteConversation(id: Long): ConversationSnapshot? {
        val conversation = getConversationById(id) ?: return null
        val snapshot = ConversationSnapshot(
            conversation,
            messages.value.filter { it.conversationId == id }.sortedBy { it.timestamp }
        )
        conversations.value = conversations.value.filterNot { it.id == id }
        messages.value = messages.value.filterNot { it.conversationId == id }
        return snapshot
    }

    override suspend fun restoreConversation(snapshot: ConversationSnapshot) {
        val restored = snapshot.conversation.copy(isActive = false)
        conversations.value = conversations.value.filterNot { it.id == restored.id } + restored
        val restoredIds = snapshot.messages.map { it.id }.toSet()
        messages.value = messages.value.filterNot { it.id in restoredIds } + snapshot.messages
    }

    override suspend fun deleteAllConversations() {
        conversations.value = emptyList()
        messages.value = emptyList()
    }

    override suspend fun setActiveConversation(id: Long) {
        conversations.value = conversations.value.map { it.copy(isActive = it.id == id) }
    }

    override suspend fun clearActiveConversation() {
        conversations.value = conversations.value.map { it.copy(isActive = false) }
    }

    override fun getMessages(conversationId: Long): Flow<List<ChatMessage>> =
        messages.map { list ->
            list.filter { it.conversationId == conversationId }
                .sortedBy { it.timestamp }
                .map { it.toChatMessage() }
        }

    override suspend fun addMessage(conversationId: Long, role: String, text: String): Long {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            id = nextMessageId++,
            conversationId = conversationId,
            role = role,
            text = text,
            timestamp = now
        )
        messages.value = messages.value + message
        getConversationById(conversationId)?.let { updateConversation(it.copy(updatedAt = now)) }
        return message.id
    }

    override suspend fun updateMessage(messageId: Long, text: String): Boolean {
        val message = messages.value.firstOrNull { it.id == messageId } ?: return false
        messages.value = messages.value.map { if (it.id == messageId) it.copy(text = text) else it }
        getConversationById(message.conversationId)?.let {
            updateConversation(it.copy(updatedAt = System.currentTimeMillis()))
        }
        return true
    }

    override suspend fun deleteMessage(messageId: Long): Boolean {
        val before = messages.value.size
        messages.value = messages.value.filterNot { it.id == messageId }
        return messages.value.size < before
    }

    override suspend fun deleteMessagesFrom(messageId: Long): Int {
        val first = messages.value.firstOrNull { it.id == messageId } ?: return 0
        val toDelete = messages.value.filter {
            it.conversationId == first.conversationId &&
                (it.timestamp > first.timestamp ||
                    (it.timestamp == first.timestamp && it.id >= first.id))
        }
        messages.value -= toDelete.toSet()
        return toDelete.size
    }

    override suspend fun deleteMessagesAfter(conversationId: Long, timestamp: Long) {
        messages.value = messages.value.filterNot {
            it.conversationId == conversationId && it.timestamp > timestamp
        }
    }
}
