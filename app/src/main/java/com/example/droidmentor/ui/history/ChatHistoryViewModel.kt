package com.example.droidmentor.ui.history

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.droidmentor.data.local.entity.ConversationEntity
import com.example.droidmentor.data.model.ConversationSnapshot
import com.example.droidmentor.data.repository.ConversationRepository
import com.example.droidmentor.data.model.PersistenceException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

/**
 * The possible states of the Chat History screen.
 * See the state machine: Loading -> Results | Error, Error -(retry)-> Loading.
 */
sealed class ChatHistoryUiState {

    /** The saved conversations are being loaded. */
    data object Loading : ChatHistoryUiState()

    /**
     * The saved conversations are available (the list may be empty).
     *
     * @property conversations The saved conversations, most recently updated first.
     * @property recentlyDeleted The last removed conversation while its removal can still be
     * undone, or `null` when there is nothing to undo.
     */
    data class Results(
        val conversations: List<ConversationEntity>,
        val recentlyDeleted: ConversationEntity? = null
    ) : ChatHistoryUiState()

    /**
     * The saved conversations could not be loaded. The user may retry.
     *
     * @property error The error that occurred.
     */
    data class Error(val error: PersistenceException) : ChatHistoryUiState()
}

/**
 * ViewModel responsible for managing conversational history state and actions.
 * Observes data changes from [ConversationRepository] and exposes a reactive [StateFlow].
 *
 * @property repository Repository providing database access to conversation entities.
 */
class ChatHistoryViewModel(
    private val repository: ConversationRepository
) : ViewModel() {

    /**
     * Snapshot of the last removed conversation, kept while the user may still undo the removal.
     */
    private val lastDeleted = MutableStateFlow<ConversationSnapshot?>(null)

    private val _uiState = MutableStateFlow<ChatHistoryUiState>(ChatHistoryUiState.Loading)

    /**
     * The state of the screen.
     */
    val uiState: StateFlow<ChatHistoryUiState> = _uiState.asStateFlow()

    /**
     * The ongoing observation of the saved conversations, if any. It ends when an error occurs.
     */
    private var observationJob: Job? = null

    init {
        startObserving()
    }

    /**
     * Implementation of the state transition that results from the user retrying after an error.
     * The screen moves to [ChatHistoryUiState.Loading] and the conversations are observed again.
     * If the current state is not [ChatHistoryUiState.Error], no action is taken.
     */
    fun onRetry() {
        if (_uiState.value is ChatHistoryUiState.Error)
            startObserving()
    }

    /**
     * Starts observing the saved conversations (and the undo opportunity), cancelling the ongoing
     * observation, if any. The screen moves to [ChatHistoryUiState.Loading] and then to
     * [ChatHistoryUiState.Results] each time the data changes, or to [ChatHistoryUiState.Error]
     * if it cannot be read (which ends the observation).
     */
    private fun startObserving() {
        observationJob?.cancel()
        _uiState.value = ChatHistoryUiState.Loading

        observationJob = viewModelScope.launch {
            try {
                combine(repository.allConversations, lastDeleted) { list, deleted ->
                    ChatHistoryUiState.Results(
                        conversations = list,
                        recentlyDeleted = deleted?.conversation
                    )
                }.collect { _uiState.value = it }
            } catch (e: PersistenceException) {
                _uiState.value = ChatHistoryUiState.Error(e)
            }
        }
    }

    /**
     * Deletes a conversation and its messages from the database.
     * The removal can be reverted with [undoDelete] until [dismissUndo] is called.
     *
     * @param id The unique identifier of the conversation to delete.
     */
    fun deleteConversation(id: Long) {
        viewModelScope.launch {
            repository.deleteConversation(id)?.let { snapshot -> lastDeleted.value = snapshot }
        }
    }

    /**
     * Restores the last deleted conversation, including all of its messages.
     */
    fun undoDelete() {
        val snapshot = lastDeleted.value ?: return
        lastDeleted.value = null
        viewModelScope.launch {
            repository.restoreConversation(snapshot)
        }
    }

    /**
     * Discards the possibility of undoing the last removal (e.g. the undo message timed out).
     */
    fun dismissUndo() {
        lastDeleted.value = null
    }

    /**
     * Deletes every saved conversation. This action cannot be undone.
     */
    fun deleteAllConversations() {
        lastDeleted.value = null
        viewModelScope.launch {
            repository.deleteAllConversations()
        }
    }

    /**
     * Marks the given conversation as the active session before opening it, so that it is
     * resumed automatically if the app is terminated while the conversation is open.
     *
     * @param id The conversation to open.
     * @param onReady Callback invoked (on the main thread) once the session has been marked.
     */
    fun openConversation(id: Long, onReady: (Long) -> Unit) {
        viewModelScope.launch {
            repository.setActiveConversation(id)
            onReady(id)
        }
    }

    /**
     * Creates a new conversation and invokes the callback with the new conversation ID.
     *
     * @param title The initial title for the conversation.
     * @param onCreated Callback invoked with the generated conversation ID.
     */
    fun createConversation(title: String, onCreated: (Long) -> Unit) {
        viewModelScope.launch {
            val id = repository.createConversation(title)
            onCreated(id)
        }
    }

    companion object {
        /**
         * Creates a [ViewModelProvider.Factory] for instantiating [ChatHistoryViewModel].
         *
         * @param conversationRepository Repository for the saved conversations.
         */
        fun factory(
            conversationRepository: ConversationRepository
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {ChatHistoryViewModel(conversationRepository) }
            }
    }

}
