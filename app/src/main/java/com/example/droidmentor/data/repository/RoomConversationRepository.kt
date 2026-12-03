package com.example.droidmentor.data.repository

import com.example.droidmentor.data.local.dao.ConversationDao
import com.example.droidmentor.data.local.dao.MessageDao
import com.example.droidmentor.data.local.entity.ConversationEntity
import com.example.droidmentor.data.local.entity.MessageEntity
import com.example.droidmentor.data.model.ConversationSnapshot
import kotlinx.coroutines.flow.Flow
import android.database.sqlite.SQLiteException
import com.example.droidmentor.data.model.PersistenceException
import kotlinx.coroutines.flow.catch
import androidx.room.withTransaction
import com.example.droidmentor.data.local.AppDatabase

/**
 * [ConversationRepository] implementation backed by the Room database.
 *
 * The operations that write more than once (e.g. deactivating the current conversation and
 * activating another) run in a transaction, so that they either complete as a whole or have
 * no effect, and concurrent operations cannot interleave with them.
 *
 * @param database The database, used to obtain the DAOs and to run transactions.
 */
class RoomConversationRepository(
    private val database: AppDatabase
) : ConversationRepository {

    private val conversationDao: ConversationDao = database.conversationDao()
    private val messageDao: MessageDao = database.messageDao()

    override val allConversations: Flow<List<ConversationEntity>> =
        conversationDao.getAllConversations()
            .catch { error ->
                throw if (error is SQLiteException)
                    PersistenceException("Failed to read the conversations", error)
                else error
            }

    override suspend fun getConversationById(id: Long): ConversationEntity? {
        return conversationDao.getConversationById(id)
    }

    override suspend fun getActiveConversation(): ConversationEntity? {
        return conversationDao.getActiveConversation()
    }

    override suspend fun createConversation(title: String): Long =
        database.withTransaction {
            conversationDao.clearActiveConversation()
            val now = System.currentTimeMillis()
            val conversation = ConversationEntity(
                title = title,
                createdAt = now,
                updatedAt = now,
                isActive = true
            )
            conversationDao.insertConversation(conversation)
        }

    override suspend fun updateConversation(conversation: ConversationEntity) {
        conversationDao.updateConversation(conversation)
    }

    override suspend fun deleteConversation(id: Long): ConversationSnapshot? =
        database.withTransaction {
            val conversation = conversationDao.getConversationById(id)
                ?: return@withTransaction null
            val messages = messageDao.getMessagesForConversationSync(id)
            conversationDao.deleteConversationById(id)
            ConversationSnapshot(conversation, messages)
        }

    override suspend fun restoreConversation(snapshot: ConversationSnapshot) {
        database.withTransaction {
            conversationDao.insertConversation(snapshot.conversation.copy(isActive = false))
            if (snapshot.messages.isNotEmpty()) {
                messageDao.insertMessages(snapshot.messages)
            }
        }
    }

    override suspend fun deleteAllConversations() {
        conversationDao.deleteAllConversations()
    }

    override suspend fun setActiveConversation(id: Long) {
        database.withTransaction {
            conversationDao.clearActiveConversation()
            conversationDao.setActiveConversation(id)
        }
    }

    override suspend fun clearActiveConversation() {
        conversationDao.clearActiveConversation()
    }

    override fun getMessages(conversationId: Long): Flow<List<MessageEntity>> {
        return messageDao.getMessagesForConversation(conversationId)
    }

    override suspend fun addMessage(conversationId: Long, role: String, text: String): Long {
        val now = System.currentTimeMillis()
        val message = MessageEntity(
            conversationId = conversationId,
            role = role,
            text = text,
            timestamp = now
        )
        val messageId = messageDao.insertMessage(message)
        getConversationById(conversationId)?.let { conv ->
            conversationDao.updateConversation(conv.copy(updatedAt = now))
        }
        return messageId
    }

    override suspend fun updateMessage(messageId: Long, text: String): Boolean {
        val message = messageDao.getMessageById(messageId) ?: return false
        messageDao.updateMessage(message.copy(text = text))
        getConversationById(message.conversationId)?.let { conv ->
            conversationDao.updateConversation(conv.copy(updatedAt = System.currentTimeMillis()))
        }
        return true
    }

    override suspend fun deleteMessage(messageId: Long): Boolean {
        return messageDao.deleteMessageById(messageId) > 0
    }

    override suspend fun deleteMessagesFrom(messageId: Long): Int {
        return messageDao.deleteMessagesFrom(messageId)
    }

    override suspend fun deleteMessagesAfter(conversationId: Long, timestamp: Long) {
        messageDao.deleteMessagesAfter(conversationId, timestamp)
    }
}
