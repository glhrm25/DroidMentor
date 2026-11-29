package com.example.droidmentor.ui.chat

import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.droidmentor.networking.StatusInternet
import com.example.droidmentor.data.services.chat.Content
import com.example.droidmentor.data.services.chat.GeminiApiService
import com.example.droidmentor.data.model.chat.ChatMessage
import com.example.droidmentor.data.model.chat.Role
import com.example.droidmentor.buildLLogTag
import com.example.droidmentor.R
import com.example.droidmentor.data.model.chat.MessageContent
import com.example.droidmentor.data.model.chat.toChatMessage
import com.example.droidmentor.data.repository.ConversationRepository
import com.example.droidmentor.data.services.chat.ChatAPIService
import com.example.droidmentor.networking.NetworkInfo
import com.example.droidmentor.ui.history.ChatHistoryActivity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext


/**
 * ViewModel responsible for managing the state and business logic of the active chat screen.
 * Maintains conversation history in memory, updates UI state flows, and coordinates
 * asynchronous request processing with [GeminiApiService].
 */
class ActiveChatViewModel(
    private val apiService: ChatAPIService,
    private val conversationRepository: ConversationRepository,
    networkMonitor: NetworkInfo,
    private val savedStateHandle: SavedStateHandle
): ViewModel() {

    private val logTag = buildLLogTag(this::class.java.simpleName)

    private val chatId get() = savedStateHandle.get<Long>(CHAT_ID_KEY)
    private val _state = MutableStateFlow(ChatUIState())
    val state: StateFlow<ChatUIState> = _state.asStateFlow()

    val isOnline: StateFlow<StatusInternet> = networkMonitor.isOnline
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatusInternet.StatusIdle)

    private var workingJob: Job? = null

    private val isBusy get() = _state.value.status !is ChatStatus.Idle || workingJob?.isActive == true

    init {
        Log.v(logTag, "init on ${hashCode()}")
        viewModelScope.launch {
            _state.set { current -> current.copy(messages = getStoredMessages()) }
        }
    }

    private suspend fun getStoredMessages(): List<ChatMessage> =
        chatId?.let { chatId ->
            conversationRepository.getMessages(chatId)
                .first()
                .map { msg ->
                    msg.toChatMessage()
                }
        } ?: emptyList()

    private fun launchWork(block: suspend () -> Unit) {
        val job = viewModelScope.launch { block() }
        workingJob = job
        job.invokeOnCompletion {
            if (workingJob === job) workingJob = null
        }
    }

    /**
     * Sends a new user message to the chat.
     * Appends the user's message to the local state and starts a response generation through [startGeneration].
     *
     * @param userText The raw text string entered by the user.
     */
    fun sendMessage(userText: String) {
        if (!isBusy) {
            launchWork { execOp { saveAndGenerate(userText.trim()) } }
        }
    }

    private suspend fun saveAndGenerate(text: String) {
        val newMessage = saveMessage(MessageContent(text = text, sender = Role.USER))
        _state.set { it.copy(messages = it.messages + newMessage) }
        startGeneration()
    }

    private suspend fun saveMessage(msg: MessageContent): ChatMessage {
        val id = chatId ?: conversationRepository
            .createConversation(msg.text)
            .also { savedStateHandle[CHAT_ID_KEY] = it }

        return ChatMessage(
            id = conversationRepository.addMessage(id, msg.sender.toString(), msg.text),
            text = msg.text,
            sender = msg.sender
        )
    }

    /**
     * Requests a response from the mentor for the current conversation.
     * Sets the status to [ChatStatus.Loading], converts the chat history into
     * API-compatible [Content] objects and collects the response stream from
     * [GeminiApiService] in a coroutine stored in [workingJob].
     *
     * The first chunk creates the model's message and moves the status to
     * [ChatStatus.Receiving]; each following chunk is appended to that message.
     * If the stream fails, the status becomes [ChatStatus.Error] (any partial
     * response is kept in the history). When the coroutine ends, whether normally or by cancellation,
     * the status returns to [ChatStatus.Idle] and [workingJob] is cleared, unless it is an error.
     */
    private suspend fun startGeneration() {
        if (_state.value.status !is ChatStatus.Idle && _state.value.status !is ChatStatus.Error) {
            return
        }

        _state.set { current -> current.copy(status = ChatStatus.Loading) }

        // Maps domain messages to API request history objects
        val conversationHistory = _state.value.messages.map { msg -> msg.toContent() }
        var replyId: Long? = null       // this allows to identify if a response was actually generated or not

        // Asynchronous request to the Gemini API
        try {
            execOp {
                apiService.generateContentStream(conversationHistory)
                    .collect { chunk ->
                        if (replyId == null) { // first chunk
                            val newMessage = saveMessage(MessageContent(text = chunk, sender = Role.MODEL))
                            replyId = newMessage.id
                            _state.set { current -> current.copy(messages = current.messages + newMessage, status = ChatStatus.Receiving) }
                        } else {
                            _state.set { current ->
                                val lastMessage = current.messages.last()
                                current.copy(messages = current.messages.dropLast(1) + lastMessage.copy(text = lastMessage.text + chunk), status = ChatStatus.Receiving)
                            }
                        }
                    }
            }
        } finally {
            replyId?.let {
                withContext(NonCancellable) {       // Updates the mentors message even if the response was cancelled
                    execOp {
                        val lastMessage = _state.value.messages.last()
                        conversationRepository.updateMessage(lastMessage.id, lastMessage.text)
                    }
                }
            }

            if (_state.value.status !is ChatStatus.Error)       // Error status must be preserved
                _state.set { current -> current.copy(status = ChatStatus.Idle) }
        }
    }

    private fun handleError(e: Exception) {
        if (_state.value.status !is ChatStatus.Error)       // Doesn't override previous errors
            _state.set { current ->
                current.copy(
                    status = ChatStatus.Error(
                        R.string.active_chat_default_error_message,
                        e.message ?: ""
                    )
                )
            }
    }

    private suspend fun execOp(op: suspend () -> Unit) =
        try {
            op()
        } catch(e: Exception) {
            if (e is CancellationException)     // cancellation exceptions must be propagated
                throw e

            handleError(e)
        }

    /**
     * Clears the current error state, returning the chat to [ChatStatus.Idle].
     * It does not change the message history.
     */
    fun dismissError(){
        if (_state.value.status is ChatStatus.Error) {
            _state.set { current -> current.copy(status = ChatStatus.Idle) }
        }
    }

    /**
     * Retries the last request after an error.
     * If the last message is a (partial) response from the model, it is discarded
     * so that the history ends with the user's message, and a new generation is
     * started through [startGeneration].
     */
    fun retryLastRequest() {
        if (_state.value.status !is ChatStatus.Error || workingJob?.isActive == true) {
            return
        }

        launchWork {
            execOp {
                val lastMessage = _state.value.messages.lastOrNull()
                if (lastMessage?.sender == Role.MODEL) {
                    conversationRepository.deleteMessage(lastMessage.id)
                    _state.set { current -> current.copy(messages = current.messages.dropLast(1)) }
                }

                startGeneration()
            }
        }
    }

    /**
     * Cancels the response currently being generated, if any.
     * Any text already received is kept in the history. The status returns to
     * [ChatStatus.Idle] once the canceled coroutine finishes (see [startGeneration]).
     */
    fun cancelResponse() {
        workingJob?.cancel()
    }

    fun editMessage(oldMessage: ChatMessage, newText: String) {
        if (isBusy) return

        launchWork {
            execOp {
                conversationRepository.deleteMessagesFrom(oldMessage.id)

                val index = _state.value.messages.indexOfFirst { it.id == oldMessage.id }
                _state.set{ current -> current.copy(messages = _state.value.messages.take(index)) }

                saveAndGenerate(newText.trim())
            }
        }
    }

    private inline fun <T> MutableStateFlow<T>.set(transform: (current: T) -> T) {
        value = transform(value)
    }

    companion object {
        const val CHAT_ID_KEY = ChatHistoryActivity.EXTRA_CONVERSATION_ID

        fun factory(
            chatApiService: ChatAPIService,
            conversationRepository: ConversationRepository,
            networkMonitor : NetworkInfo
        ): ViewModelProvider.Factory =
            viewModelFactory {
                initializer { ActiveChatViewModel(chatApiService, conversationRepository, networkMonitor,createSavedStateHandle()) }
            }
    }
}
