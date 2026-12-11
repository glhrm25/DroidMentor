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
import com.example.droidmentor.data.model.chat.ChatMessage
import com.example.droidmentor.data.model.chat.Role
import com.example.droidmentor.buildLLogTag
import com.example.droidmentor.R
import com.example.droidmentor.data.model.chat.MessageContent
import com.example.droidmentor.data.model.chat.MissingApiKeyException
import com.example.droidmentor.data.model.chat.RequestTimeoutException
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
 *
 * Loads persisted conversation history via [conversationRepository] when a conversation ID is
 * present in [savedStateHandle], exposes reactive UI and connectivity states through [state] and
 * [isOnline], and coordinates streaming response generation with [apiService].
 *
 * @property apiService Service responsible for streaming generated responses from the AI model.
 * @property conversationRepository Repository used to create conversations and persist, update, or delete messages.
 * @param networkMonitor Connectivity observer exposed through [isOnline].
 * @property savedStateHandle State handle used to read and persist the active conversation ID ([CHAT_ID_KEY]).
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

    /**
     * Reactive stream of the current chat screen state, including message history and request status.
     */
    val state: StateFlow<ChatUIState> = _state.asStateFlow()

    /**
     * Reactive stream reflecting the device's current internet connectivity status.
     */
    val isOnline: StateFlow<StatusInternet> = networkMonitor.isOnline
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StatusInternet.StatusIdle)

    private var workingJob: Job? = null

    private val isBusy get() = _state.value.status !is ChatStatus.Idle || workingJob?.isActive == true

    init {
        Log.v(logTag, "init on ${hashCode()}")
        viewModelScope.launch {
            execOp{
                val messages = getStoredMessages()
                val title = chatId?.let { conversationRepository.getConversationById(it)?.title }
                _state.set { current -> current.copy(messages = messages, title = title) }
            }
        }
    }

    /**
     * Loads the stored messages for the current [chatId] from [conversationRepository],
     * or returns an empty list if no conversation has been created yet.
     */
    private suspend fun getStoredMessages(): List<ChatMessage> =
        chatId?.let { chatId ->
            conversationRepository.getMessages(chatId)
                .first()
                .map { msg ->
                    msg.toChatMessage()
                }
        } ?: emptyList()

    /**
     * Launches a coroutine in [viewModelScope], tracking it in [workingJob] until completion.
     *
     * @param block Suspending operation to execute.
     */
    private fun launchWork(block: suspend () -> Unit) {
        val job = viewModelScope.launch { block() }
        workingJob = job
        job.invokeOnCompletion {
            if (workingJob === job) workingJob = null
        }
    }

    /**
     * Sends a new user message to the chat.
     *
     * Ignored if the ViewModel is currently busy processing another operation.
     * Trims [userText], persists the message, appends it to [state], and triggers
     * response generation through [startGeneration].
     *
     * @param userText The raw text string entered by the user.
     */
    fun sendMessage(userText: String) {
        if (!isBusy) {
            launchWork { execOp { saveAndGenerate(userText.trim()) } }
        }
    }

    /**
     * Persists a user message with [text], appends it to [state], and starts response generation.
     *
     * @param text Sanitized user message text.
     */
    private suspend fun saveAndGenerate(text: String) {
        val newMessage = saveMessage(MessageContent(text = text, sender = Role.USER))
        _state.set { it.copy(messages = it.messages + newMessage) }
        startGeneration()
    }

    /**
     * Persists [msg] in [conversationRepository], creating a new conversation and storing its ID
     * in [savedStateHandle] if [chatId] is not yet set.
     *
     * @param msg Domain content and sender role of the message to save.
     * @return The persisted [ChatMessage] assigned its database ID.
     */
    private suspend fun saveMessage(msg: MessageContent): ChatMessage {
        val id = chatId ?: conversationRepository
            .createConversation(msg.text)
            .also {
                savedStateHandle[CHAT_ID_KEY] = it
                _state.set{ current -> current.copy(title = msg.text) }
            }

        return ChatMessage(
            id = conversationRepository.addMessage(id, msg.sender.toString(), msg.text),
            text = msg.text,
            sender = msg.sender
        )
    }

    /**
     * Requests a streaming response from [apiService] for the current conversation history.
     *
     * Transitions [state] to [ChatStatus.Loading] and maps the current messages into API-compatible
     * [Content] objects. The first received chunk persists a new [Role.MODEL] message and moves
     * the status to [ChatStatus.Receiving]; subsequent chunks are appended to that message.
     *
     * In the `finally` block, if any reply was generated, its final accumulated text is persisted
     * inside [NonCancellable] so partial responses survive cancellation. Unless an error occurred,
     * the status is reset to [ChatStatus.Idle].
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

    /**
     * Updates [state] with a [ChatStatus.Error] containing details from [e],
     * preserving any pre-existing error state.
     *
     * @param e The exception caught during an operation.
     */
    private fun handleError(e: Exception) {
        if (_state.value.status !is ChatStatus.Error)       // Doesn't override previous errors
            _state.set { current ->
                val (messageId, detailedMessage) = when (e) {
                    is MissingApiKeyException -> Pair(R.string.active_chat_missing_key_message, "No api key")
                    is RequestTimeoutException -> Pair(R.string.active_chat_default_error_message, "A ligação excedeu o tempo limite. Tenta novamente.")

                    else -> Pair(R.string.active_chat_default_error_message, e.message ?: "Erro desconhecido.")
                }

                current.copy(status = ChatStatus.Error(messageId, detailedMessage))
            }
    }

    /**
     * Executes [op] safely, propagating [CancellationException] while routing any other
     * [Exception] to [handleError].
     *
     * @param op Suspending block to execute.
     */
    private suspend fun execOp(op: suspend () -> Unit) =
        try {
            op()
        } catch(e: Exception) {
            if (e is CancellationException)     // cancellation exceptions must be propagated
                throw e

            handleError(e)
        }

    /**
     * Clears the currently active conversation in [conversationRepository] and invokes [onLeft]
     * once the operation finishes.
     *
     * @param onLeft Callback executed after the active conversation has been cleared (e.g., to finish
     * the hosting screen or navigate back).
     */
    fun leaveChat(onLeft: () -> Unit) {
        viewModelScope.launch {
            execOp { conversationRepository.clearActiveConversation() }
            onLeft()
        }
    }

    /**
     * Clears the current error state, returning the chat to [ChatStatus.Idle]
     * without modifying the message history.
     */
    fun dismissError(){
        if (_state.value.status is ChatStatus.Error) {
            _state.set { current -> current.copy(status = ChatStatus.Idle) }
        }
    }

    /**
     * Retries the last request after a failure.
     *
     * Ignored unless [state] is currently [ChatStatus.Error] and no job is active.
     * If the last message in the history is a partial response from [Role.MODEL], it is deleted
     * from both [conversationRepository] and [state] before restarting generation via [startGeneration].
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
     * Cancels the active response generation job, if any.
     *
     * Any partial response text received up to cancellation is preserved in history and
     * persisted, and the status returns to [ChatStatus.Idle] once the coroutine finishes.
     */
    fun cancelResponse() {
        workingJob?.cancel()
    }

    /**
     * Replaces an existing user message with [newText] and regenerates the conversation from that point.
     *
     * Ignored if the ViewModel is currently busy. Deletes [oldMessage] and all subsequent messages
     * from [conversationRepository] and [state], then persists the trimmed [newText] and triggers
     * a new response via [saveAndGenerate].
     *
     * @param oldMessage The existing [ChatMessage] being edited.
     * @param newText The updated text entered by the user.
     */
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

    /**
     * Atomically updates the value of this [MutableStateFlow] using [transform].
     */
    private inline fun <T> MutableStateFlow<T>.set(transform: (current: T) -> T) {
        value = transform(value)
    }

    companion object {
        /**
         * Key used in [SavedStateHandle] to store and retrieve the active conversation ID.
         */
        const val CHAT_ID_KEY = ChatHistoryActivity.EXTRA_CONVERSATION_ID

        /**
         * Creates a [ViewModelProvider.Factory] for instantiating [ActiveChatViewModel] with
         * its required dependencies and a [SavedStateHandle].
         *
         * @param chatApiService Service used to stream responses from the AI model.
         * @param conversationRepository Repository for managing persisted conversations and messages.
         * @param networkMonitor Monitor providing internet connectivity updates.
         */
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
