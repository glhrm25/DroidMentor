package com.example.droidmentor.ui.chat

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.droidmentor.R
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveable
import com.example.droidmentor.networking.StatusInternet
import com.example.droidmentor.data.model.chat.ChatMessage
import com.example.droidmentor.data.model.chat.Role
import com.example.droidmentor.ui.chat.components.ChatBubble
import com.example.droidmentor.ui.chat.components.ChatErrorBanner
import com.example.droidmentor.ui.chat.components.ChatInputBar
import com.example.droidmentor.ui.chat.components.EditMessageBubble
import com.example.droidmentor.ui.chat.components.EmptyChatPlaceholder
import com.example.droidmentor.ui.chat.components.TopBarBanner


/**
 * Stateful composable that acts as the entry point for the chat screen.
 * It connects the [ActiveChatViewModel] to the UI: it observes the ViewModel's
 * state ([ChatUIState]) and forwards the user's actions (send, retry, dismiss
 * error, stop) to the ViewModel, delegating all rendering to the stateless
 * [ActiveChatScreenContent].
 *
 * @param modifier Modifier for layout adjustments on the main container.
 * @param viewModel The ViewModel that manages business logic and the Gemini API state.
 * @param onNavigateBack Callback triggered to navigate back to the previous screen.
 */
@Composable
fun ActiveChatScreen(
    modifier: Modifier = Modifier,
    viewModel: ActiveChatViewModel,
    onNavigateBack: () -> Unit
) {
    val state by viewModel.state.collectAsState()
    val internetStatus by viewModel.isOnline.collectAsState()

    ActiveChatScreenContent(
        messages = state.messages,
        onSendMessage = viewModel::sendMessage,
        onNavigateBack = onNavigateBack,
        status = state.status,
        onRetry =  viewModel::retryLastRequest,
        onDismiss = viewModel::dismissError,
        onStop = viewModel::cancelResponse,
        onEditMessage = viewModel::editMessage,
        internetStatus = internetStatus,
        modifier = modifier
    )
}


/**
 * Stateless composable that builds the chat's visual structure.
 * It contains the top app bar, the message list (with automatic scrolling
 * to the latest message and inline message editing), the error banner shown when
 * [status] is an error, a snackbar for connectivity alerts, and the bottom input bar,
 * whose action button switches between send and stop depending on [status].
 *
 * @param messages The current list of messages in the chat history.
 * @param onSendMessage Callback triggered when the user sends a new message.
 * @param onNavigateBack Callback triggered to navigate back to the previous screen.
 * @param status The current state of the chat (idle, loading, receiving or error).
 * It determines whether the stop button is shown, whether message actions are enabled,
 * and whether sending is allowed.
 * @param onRetry Callback invoked to resend the last message after an error occurs.
 * @param onDismiss Callback invoked to clear the current error state and hide the error message.
 * @param onStop Callback invoked when the user taps the stop button to cancel the
 * response being generated.
 * @param onEditMessage Callback invoked when the user confirms an edit to an existing message,
 * receiving the original [ChatMessage] and the updated text.
 * @param internetStatus The current network connectivity state of the device.
 * Determines whether sending messages is enabled and triggers an offline snackbar when disconnected.
 * @param modifier Modifier for the Scaffold root.
 */
@Composable
fun ActiveChatScreenContent(
    messages: List<ChatMessage>,
    onSendMessage: (String) -> Unit,
    onNavigateBack: () -> Unit,
    status: ChatStatus,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    onStop: () -> Unit,
    onEditMessage: (oldMessage: ChatMessage, newText: String) -> Unit,
    internetStatus: StatusInternet,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    val snackbarHostState = remember { SnackbarHostState() }
    var inputText by remember { mutableStateOf("") }
    val lastMessageLength = messages.lastOrNull()?.text?.length ?: 0

    val isWaiting = status is ChatStatus.Loading
    val isReceiving = status is ChatStatus.Receiving
    val isBusy = isWaiting || isReceiving

    var selectedId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var editText by rememberSaveable { mutableStateOf("") }

    // Selection and editing only make sense while the chat is idle
    LaunchedEffect(status) {
        if (status !is ChatStatus.Idle) {
            selectedId = null
            editingId = null
        }
    }

    LaunchedEffect(internetStatus) {
        if (internetStatus is StatusInternet.StatusOff) {
            snackbarHostState.showSnackbar(
                message = "Sem ligação à Internet. As mensagens não serão enviadas.",
                duration = SnackbarDuration.Short
            )
        }
    }

    // Scrolls to the bottom everytime there's a new message
    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    LaunchedEffect(lastMessageLength, status) {
        // !listState.isScrollInProgress -> User is not scrolling
        if (isReceiving && !listState.isScrollInProgress) {
            withFrameNanos { }
            val totalItems = listState.layoutInfo.totalItemsCount
            if (totalItems > 0) {
                listState.scrollToItem(totalItems - 1)
            }
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { TopBarBanner(stringResource(R.string.app_name) ,onNavigateBack ) } ,
        bottomBar = {
            Column{
                if (status is ChatStatus.Error) {
                    ChatErrorBanner(
                        message = stringResource(id = status.messageId, status.detailedMessage),
                        onRetry = onRetry,
                        onDismiss = onDismiss
                    )
                }

                ChatInputBar(
                    text = inputText,
                    onTextChanged = { inputText = it },
                    sendEnabled = (status is ChatStatus.Idle) && (internetStatus is StatusInternet.StatusOn),
                    onSend = {
                        if (inputText.isNotBlank()) {
                            onSendMessage(inputText)
                            inputText = ""
                        }
                    },
                    onStop = onStop,
                    stopEnabled = isBusy
                )
            }
        }
    ) { innerPadding ->        // space left between top bar and bottom bar
        Box(
            modifier = modifier
        ) {
            if (messages.isEmpty()) {
                EmptyChatPlaceholder(modifier = Modifier.align(Alignment.Center))
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 16.dp),
                contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)       // space between the message bubbles
            ) {
                items(messages, key = { it.id }) { message ->
                    if (editingId == message.id) {
                        EditMessageBubble(
                            text = editText,
                            onTextChange = { editText = it },
                            confirmEnabled = editText.isNotBlank() && editText.trim() != message.text,
                            onCancel = { editingId = null },
                            onConfirm = {
                                onEditMessage(message, editText.trim())
                                editingId = null
                            }
                        )
                    } else {
                        val canAct = message.sender == Role.USER
                                && status is ChatStatus.Idle
                                && editingId == null

                        val actions = if (canAct) listOf(
                            MessageAction(Icons.Outlined.Edit, R.string.message_edit_button_desc) {
                                selectedId = null
                                editText = message.text
                                editingId = message.id
                            }
                        ) else emptyList()

                        ChatBubble(
                            message = message,
                            actions = actions,
                            actionsVisible = canAct && selectedId == message.id,
                            isReceiving = isReceiving && message.id == messages.last().id,
                            onClick = if (canAct) {
                                { selectedId = if (selectedId == message.id) null else message.id }
                            } else null
                        )
                    }
                }

                if (isWaiting) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(36.dp),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }

                item(key = "bottom_spacer") {
                    Spacer(modifier = Modifier.height(16.dp))
                }
            }
        }
    }
}


@Preview(showBackground = true, name = "Normal chat")
@Composable
fun ActiveChatScreenPreview() {
    var currentId = 0L
    MaterialTheme {
        val dummyMessages = remember {
            mutableStateListOf(
                ChatMessage("Hi mentor!", Role.USER, currentId++),
                ChatMessage("Hi user!", Role.MODEL, currentId++)
            )
        }

        ActiveChatScreenContent(
            messages = dummyMessages,
            status = ChatStatus.Idle,
            onSendMessage = { msg ->
                dummyMessages.add(ChatMessage(msg, Role.USER, currentId++))
                dummyMessages.add(ChatMessage("This is a preview of an answer from the mentor", Role.MODEL, currentId++))
            },
            onRetry = {},
            onDismiss = {},
            onNavigateBack = {},
            onStop = {},
            onEditMessage = { _, _ -> },
            internetStatus = StatusInternet.StatusOn
        )
    }
}

@Preview(showBackground = true, name = "Chat loading")
@Composable
fun ActiveChatScreenLoadingPreview() {
    MaterialTheme {
        val dummyMessages = remember {
            mutableStateListOf(
                ChatMessage("Hello mentor!", Role.USER, 1)
            )
        }

        ActiveChatScreenContent(
            messages = dummyMessages,
            status = ChatStatus.Loading,
            onSendMessage = { },
            onRetry = {},
            onDismiss = {},
            onNavigateBack = {},
            onStop = {},
            onEditMessage = { _, _ -> },
            internetStatus = StatusInternet.StatusOn
        )
    }
}

@Preview(showBackground = true, name = "Chat error")
@Composable
fun ActiveChatScreenErrorPreview() {
    MaterialTheme {
        val dummyMessages = remember {
            mutableStateListOf(
                ChatMessage("Hello mentor!", Role.USER, 1)
            )
        }

        ActiveChatScreenContent(
            messages = dummyMessages,
            status = ChatStatus.Error(
                messageId = R.string.active_chat_default_error_message,
                detailedMessage = "Não foi possível obter resposta. Verifica a ligação."
            ),
            onSendMessage = {},
            onNavigateBack = {},
            onRetry = {},
            onDismiss = {},
            onStop = {},
            onEditMessage = { _, _ -> },
            internetStatus = StatusInternet.StatusOff
        )
    }
}