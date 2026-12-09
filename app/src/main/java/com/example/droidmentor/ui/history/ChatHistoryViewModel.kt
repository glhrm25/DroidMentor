package com.example.droidmentor.ui.history

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.droidmentor.R
import com.example.droidmentor.data.local.entity.ConversationEntity
import com.example.droidmentor.data.model.ConversationSnapshot
import com.example.droidmentor.data.repository.ConversationRepository
import com.example.droidmentor.data.model.PersistenceException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job

/**
 * A failed operation on the saved conversations (e.g. a removal), shown to the user while the
 * list remains visible.
 *
 * @property messageId String resource ID representing the user-facing error summary.
 * @property detailedMessage Additional details formatted into the error message.
 */
data class OperationError(
    @StringRes val messageId: Int,
    val detailedMessage: String
)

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
     * @property operationError The last operation that failed, or `null` if there is none to show.
     */
    data class Results(
        val conversations: List<ConversationEntity>,
        val recentlyDeleted: ConversationEntity? = null,
        val operationError: OperationError? = null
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

    /**
     * The last operation that failed, shown to the user until dismissed or retried.
     */
    private val operationError = MutableStateFlow<OperationError?>(null)

    /**
     * The operation that failed last, kept so that it can be retried.
     */
    private var failedOperation: (suspend () -> Unit)? = null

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
     * Starts observing the saved conversations (the undo opportunity and the operation error
     * included), cancelling the ongoing observation, if any. The screen moves to
     * [ChatHistoryUiState.Loading] and then to [ChatHistoryUiState.Results] each time the data
     * changes, or to [ChatHistoryUiState.Error] if it cannot be read (which ends the observation).
     */
    private fun startObserving() {
        observationJob?.cancel()
        _uiState.value = ChatHistoryUiState.Loading

        observationJob = viewModelScope.launch {
            try {
                combine(repository.allConversations, lastDeleted, operationError) { list, deleted, error ->
                    ChatHistoryUiState.Results(
                        conversations = list,
                        recentlyDeleted = deleted?.conversation,
                        operationError = error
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
    fun deleteConversation(id: Long) = launchOp {
        repository.deleteConversation(id)?.let { snapshot -> lastDeleted.value = snapshot }
    }

    /**
     * Restores the last deleted conversation, including all of its messages.
     */
    fun undoDelete() {
        val snapshot = lastDeleted.value ?: return
        lastDeleted.value = null
        launchOp { repository.restoreConversation(snapshot) }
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
        launchOp { repository.deleteAllConversations() }
    }

    /**
     * Marks the given conversation as the active session before opening it, so that it is
     * resumed automatically if the app is terminated while the conversation is open.
     *
     * @param id The conversation to open.
     * @param onReady Callback invoked (on the main thread) once the session has been marked.
     */
    fun openConversation(id: Long, onReady: (Long) -> Unit) = launchOp {
        repository.setActiveConversation(id)
        onReady(id)
    }

    /**
     * Clears the current operation error without retrying it.
     */
    fun dismissError() {
        operationError.value = null
        failedOperation = null
    }

    /**
     * Retries the operation that failed last. Ignored if there is no such operation.
     */
    fun retryLastOperation() {
        val op = failedOperation ?: return
        dismissError()
        launchOp(op)
    }

    /**
     * Launches [op] in [viewModelScope], routing its failure to [handleError].
     *
     * @param op Suspending operation to execute.
     */
    private fun launchOp(op: suspend () -> Unit) {
        viewModelScope.launch { execOp(op) }
    }

    /**
     * Executes [op] safely, propagating [CancellationException] while routing any other
     * [Exception] to [handleError].
     *
     * @param op Suspending operation to execute.
     */
    private suspend fun execOp(op: suspend () -> Unit) =
        try {
            op()
        } catch (e: Exception) {
            if (e is CancellationException)     // cancellation exceptions must be propagated
                throw e

            handleError(e, op)
        }

    /**
     * Records the failure of [op], so that it is shown to the user and can be retried,
     * preserving any pre-existing error.
     *
     * @param e The exception caught during the operation.
     * @param op The operation that failed.
     */
    private fun handleError(e: Exception, op: suspend () -> Unit) {
        if (operationError.value != null) return       // Doesn't override previous errors

        val detailedMessage = when (e) {
            is PersistenceException -> e.message ?: "The saved data could not be accessed."
            else -> e.message ?: "Unknown error."
        }
        failedOperation = op
        operationError.value =
            OperationError(R.string.chat_history_operation_error_message, detailedMessage)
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
                initializer { ChatHistoryViewModel(conversationRepository) }
            }
    }
}
