package com.example.droidmentor.data.repository

import com.example.droidmentor.data.local.dao.ConversationDao
import com.example.droidmentor.data.local.dao.MessageDao
import com.example.droidmentor.data.local.entity.ConversationEntity
import com.example.droidmentor.data.local.entity.MessageEntity
import com.example.droidmentor.data.local.entity.toChatMessage
import com.example.droidmentor.data.model.chat.ChatMessage
import com.example.droidmentor.data.local.entity.toDomain
import com.example.droidmentor.data.local.entity.toEntity
import com.example.droidmentor.data.model.Conversation
import com.example.droidmentor.data.model.ConversationSnapshot
import kotlinx.coroutines.flow.Flow
import android.database.sqlite.SQLiteException
import com.example.droidmentor.data.model.PersistenceException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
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

    private fun <R> Flow<R>.translatingErrors(errorMessage: String): Flow<R> =
        catch { error ->
            throw if (error is SQLiteException) PersistenceException(errorMessage, error) else error
        }
    private suspend fun <R>execute(func: suspend () -> (R)): R {
        return try {
            func()
        } catch (e: SQLiteException) {
            throw PersistenceException("Failed to read the conversations", e)
        }
    }

    override val allConversations: Flow<List<Conversation>> =
        conversationDao.getAllConversations()
            .map { list -> list.map { it.toDomain() } }
            .translatingErrors("Failed to read the conversations")

    override suspend fun getConversationById(id: Long): Conversation? {
        return execute{conversationDao.getConversationById(id)?.toDomain()}
    }

    override suspend fun getActiveConversation(): Conversation? {
        return execute{conversationDao.getActiveConversation()?.toDomain()}
    }

    override suspend fun createConversation(title: String): Long =
        execute{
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
        }

    override suspend fun deleteConversation(id: Long): ConversationSnapshot? =
        execute{
            database.withTransaction {
                val conversation = conversationDao.getConversationById(id)
                    ?: return@withTransaction null
                val messages = messageDao.getMessagesForConversationSync(id)
                conversationDao.deleteConversationById(id)
                ConversationSnapshot(conversation.toDomain(), messages)
            }
        }

    override suspend fun restoreConversation(snapshot: ConversationSnapshot) {
        execute{
            database.withTransaction {
                conversationDao.insertConversation(snapshot.conversation.copy(isActive = false).toEntity())
                if (snapshot.messages.isNotEmpty()) {
                    messageDao.insertMessages(snapshot.messages)
                }
            }
        }
    }

    override suspend fun deleteAllConversations() {
        execute{conversationDao.deleteAllConversations()}
    }

    override suspend fun setActiveConversation(id: Long) {
        execute{
            database.withTransaction {
                conversationDao.clearActiveConversation()
                conversationDao.setActiveConversation(id)
            }
        }
    }

    override suspend fun clearActiveConversation() {
        execute{conversationDao.clearActiveConversation()}
    }

    override fun getMessages(conversationId: Long): Flow<List<ChatMessage>> =
        messageDao.getMessagesForConversation(conversationId)
            .map { list -> list.map { it.toChatMessage() } }
            .translatingErrors("Failed to read the messages")

    override suspend fun addMessage(conversationId: Long, role: String, text: String): Long =
        execute{
            val now = System.currentTimeMillis()

            val message = MessageEntity(
                conversationId = conversationId,
                role = role,
                text = text,
                timestamp = now
            )
            val messageId = messageDao.insertMessage(message)
            conversationDao.getConversationById(conversationId)?.let { conv ->
                conversationDao.updateConversation(conv.copy(updatedAt = now))
            }
            messageId
        }


    override suspend fun updateMessage(messageId: Long, text: String): Boolean =
        execute{
            val message = messageDao.getMessageById(messageId) ?: return@execute false
            messageDao.updateMessage(message.copy(text = text))
            conversationDao.getConversationById(message.conversationId)?.let { conv ->
                conversationDao.updateConversation(conv.copy(updatedAt = System.currentTimeMillis()))
            }
            true
        }

    override suspend fun deleteMessage(messageId: Long): Boolean {
        return execute{messageDao.deleteMessageById(messageId) > 0}
    }

    override suspend fun deleteMessagesFrom(messageId: Long): Int {
        return execute{messageDao.deleteMessagesFrom(messageId)}
    }

    override suspend fun deleteMessagesAfter(conversationId: Long, timestamp: Long) {
        execute{messageDao.deleteMessagesAfter(conversationId, timestamp)}
    }
}
