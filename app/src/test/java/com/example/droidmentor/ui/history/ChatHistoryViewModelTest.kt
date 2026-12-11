package com.example.droidmentor.ui.history

import com.example.droidmentor.MainDispatcherRule
import com.example.droidmentor.data.repository.FakeConversationRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import com.example.droidmentor.data.local.entity.ConversationEntity
import com.example.droidmentor.data.model.ConversationSnapshot
import com.example.droidmentor.data.model.PersistenceException
import com.example.droidmentor.data.repository.ConversationRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

class ChatHistoryViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository = FakeConversationRepository()

    private suspend fun seedConversationWithMessages(title: String): Long {
        val id = repository.createConversation(title)
        repository.addMessage(id, "USER", "Question about $title")
        repository.addMessage(id, "MODEL", "Answer about $title")
        return id
    }

    private suspend fun conversationIds() = repository.allConversations.first().map { it.id }

    @Test
    fun `deleteConversation removes the conversation and its messages`() = runTest {
        // Arrange
        val keptId = seedConversationWithMessages("Kept")
        val removedId = seedConversationWithMessages("Removed")
        val vm = ChatHistoryViewModel(repository)

        // Act
        vm.deleteConversation(removedId)

        // Assert
        assertEquals(listOf(keptId), conversationIds())
        assertTrue(repository.getMessages(removedId).first().isEmpty())
        assertEquals(2, repository.getMessages(keptId).first().size)
    }

    @Test
    fun `deleteConversation exposes the removed conversation for undo`() = runTest {
        // Arrange
        val id = seedConversationWithMessages("Removed")
        val vm = ChatHistoryViewModel(repository)
        backgroundScope.launch { vm.uiState.collect {} }

        // Act
        vm.deleteConversation(id)

        // Assert
        val state = vm.uiState.first { (it as? ChatHistoryUiState.Results)?.recentlyDeleted != null }
                as ChatHistoryUiState.Results
        assertEquals(id, state.recentlyDeleted?.id)
        assertTrue(state.conversations.isEmpty())
    }

    @Test
    fun `undoDelete restores the conversation and all of its messages`() = runTest {
        // Arrange
        val id = seedConversationWithMessages("Restored")
        val originalMessages = repository.getMessages(id).first()
        val vm = ChatHistoryViewModel(repository)
        vm.deleteConversation(id)

        // Act
        vm.undoDelete()

        // Assert
        assertEquals(listOf(id), conversationIds())
        assertEquals(originalMessages, repository.getMessages(id).first())
        assertFalse(repository.getConversationById(id)!!.isActive)
    }

    @Test
    fun `dismissUndo makes the removal permanent`() = runTest {
        // Arrange
        val id = seedConversationWithMessages("Removed")
        val vm = ChatHistoryViewModel(repository)
        backgroundScope.launch { vm.uiState.collect {} }
        vm.deleteConversation(id)

        // Act
        vm.dismissUndo()
        vm.undoDelete()

        // Assert
        assertNull((vm.uiState.value as ChatHistoryUiState.Results).recentlyDeleted)
        assertTrue(conversationIds().isEmpty())
    }

    @Test
    fun `deleteConversation with an unknown id changes nothing`() = runTest {
        // Arrange
        seedConversationWithMessages("Kept")
        val vm = ChatHistoryViewModel(repository)
        backgroundScope.launch { vm.uiState.collect {} }

        // Act
        vm.deleteConversation(999L)

        // Assert
        assertEquals(1, conversationIds().size)
        assertNull((vm.uiState.first { it is ChatHistoryUiState.Results }
                as ChatHistoryUiState.Results).recentlyDeleted)
    }

    @Test
    fun `deleteAllConversations removes every conversation and message`() = runTest {
        // Arrange
        val first = seedConversationWithMessages("First")
        val second = seedConversationWithMessages("Second")
        val vm = ChatHistoryViewModel(repository)

        // Act
        vm.deleteAllConversations()

        // Assert
        assertTrue(conversationIds().isEmpty())
        assertTrue(repository.getMessages(first).first().isEmpty())
        assertTrue(repository.getMessages(second).first().isEmpty())
    }

    @Test
    fun `openConversation marks only the selected conversation as active`() = runTest {
        // Arrange
        val first = seedConversationWithMessages("First")
        val second = seedConversationWithMessages("Second")
        val vm = ChatHistoryViewModel(repository)
        var openedId: Long? = null

        // Act
        vm.openConversation(first) { openedId = it }

        // Assert
        assertEquals(first, openedId)
        assertEquals(first, repository.getActiveConversation()?.id)
        assertFalse(repository.getConversationById(second)!!.isActive)
    }

    @Test
    fun `a database error while loading moves the screen to Error`() = runTest {
        // Arrange
        val failingRepository = FailingConversationRepository()

        // Act
        val vm = ChatHistoryViewModel(failingRepository)

        // Assert
        assertTrue(vm.uiState.value is ChatHistoryUiState.Error)
    }

    @Test
    fun `onRetry after an error loads the conversations again`() = runTest {
        // Arrange
        val failingRepository = FailingConversationRepository()
        val id = failingRepository.createConversation("Saved")
        val vm = ChatHistoryViewModel(failingRepository)
        failingRepository.failing = false

        // Act
        vm.onRetry()

        // Assert
        val state = vm.uiState.value as ChatHistoryUiState.Results
        assertEquals(listOf(id), state.conversations.map { it.id })
    }

    @Test
    fun `a database error while deleting is shown and the conversation is kept`() = runTest {
        // Arrange
        val failingRepository = FailingConversationRepository()
        failingRepository.failing = false
        val id = failingRepository.createConversation("Kept")
        val vm = ChatHistoryViewModel(failingRepository)
        failingRepository.failingWrites = true

        // Act
        vm.deleteConversation(id)

        // Assert
        val state = vm.uiState.value as ChatHistoryUiState.Results
        assertTrue(state.operationError != null)
        assertEquals(listOf(id), state.conversations.map { it.id })
    }

    @Test
    fun `retryLastOperation repeats the failed removal`() = runTest {
        // Arrange
        val failingRepository = FailingConversationRepository()
        failingRepository.failing = false
        val id = failingRepository.createConversation("Removed")
        val vm = ChatHistoryViewModel(failingRepository)
        failingRepository.failingWrites = true
        vm.deleteConversation(id)
        failingRepository.failingWrites = false

        // Act
        vm.retryLastOperation()

        // Assert
        val state = vm.uiState.value as ChatHistoryUiState.Results
        assertNull(state.operationError)
        assertTrue(state.conversations.isEmpty())
    }

    @Test
    fun `dismissError clears the operation error`() = runTest {
        // Arrange
        val failingRepository = FailingConversationRepository()
        failingRepository.failing = false
        val id = failingRepository.createConversation("Kept")
        val vm = ChatHistoryViewModel(failingRepository)
        failingRepository.failingWrites = true
        vm.deleteConversation(id)

        // Act
        vm.dismissError()

        // Assert
        assertNull((vm.uiState.value as ChatHistoryUiState.Results).operationError)
    }
}

/**
 * Repository whose list of conversations fails while [failing] is true, and whose removals fail
 * while [failingWrites] is true, simulating database errors. Every other operation is delegated
 * to an in-memory [FakeConversationRepository].
 */
private class FailingConversationRepository(
    private val delegate: FakeConversationRepository = FakeConversationRepository()
) : ConversationRepository by delegate {

    var failing = true

    var failingWrites = false

    override val allConversations: Flow<List<ConversationEntity>> = flow {
        if (failing) throw PersistenceException("database unavailable")
        emitAll(delegate.allConversations)
    }

    override suspend fun deleteConversation(id: Long): ConversationSnapshot? {
        if (failingWrites) throw PersistenceException("database unavailable")
        return delegate.deleteConversation(id)
    }
}
