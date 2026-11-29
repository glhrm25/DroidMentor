package com.example.droidmentor.chat

import com.example.droidmentor.data.local.entity.MessageEntity
import com.example.droidmentor.data.model.chat.Role
import com.example.droidmentor.data.repository.ConversationRepository
import com.example.droidmentor.data.repository.FakeConversationRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

class TestableConversationRepository(
    private val delegate: FakeConversationRepository = FakeConversationRepository()
) : ConversationRepository by delegate {

    val createdConversations = mutableListOf<Long>()

    var addFailure: (role: String) -> Throwable? = { null }
    var updateFailure: Throwable? = null
    var deleteFailure: Throwable? = null

    override suspend fun createConversation(title: String): Long =
        delegate.createConversation(title).also { createdConversations += it }

    override suspend fun addMessage(conversationId: Long, role: String, text: String): Long {
        addFailure(role)?.let { throw it }
        return delegate.addMessage(conversationId, role, text)
    }

    override suspend fun updateMessage(messageId: Long, text: String): Boolean {
        yield() // Deteta a falta de withContext(NonCancellable)
        updateFailure?.let { throw it }
        return delegate.updateMessage(messageId, text)
    }

    override suspend fun deleteMessage(messageId: Long): Boolean {
        deleteFailure?.let { throw it }
        return delegate.deleteMessage(messageId)
    }

    override suspend fun deleteMessagesFrom(messageId: Long): Int {
        deleteFailure?.let { throw it }
        return delegate.deleteMessagesFrom(messageId)
    }

    override suspend fun deleteMessagesAfter(conversationId: Long, timestamp: Long) {
        deleteFailure?.let { throw it }
        delegate.deleteMessagesAfter(conversationId, timestamp)
    }

    // ---- Helpers para os testes ----

    fun seed(conversationId: Long, vararg messages: Pair<Role, String>) = runBlocking {
        // Garante que existe uma conversa para esse ID
        if (delegate.getConversationById(conversationId) == null) {
            delegate.createConversation("Seeded")
        }
        messages.forEach { (role, text) ->
            delegate.addMessage(conversationId, role.name, text)
        }
    }

    fun stored(conversationId: Long): List<MessageEntity> = runBlocking {
        delegate.getMessages(conversationId).first()
    }
}