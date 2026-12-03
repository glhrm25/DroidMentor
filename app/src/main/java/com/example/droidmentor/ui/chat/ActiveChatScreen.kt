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
import com.example.droidmentor.ui.chat.components.ChatErrorBanner
import com.example.droidmentor.ui.chat.components.ChatInputBar
import com.example.droidmentor.ui.chat.components.EditMessageBubble
import com.example.droidmentor.ui.chat.components.EmptyChatPlaceholder
import com.example.droidmentor.ui.chat.components.ModelBubble
import com.example.droidmentor.ui.chat.components.TopBarBanner
import com.example.droidmentor.ui.chat.components.UserBubble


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
        title = state.title,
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
 * @param title The chat's title, or null to show the app name (e.g. a chat that has no messages yet)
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
    title: String?,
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

    val offlineMessage = stringResource(R.string.no_internet_message)
    LaunchedEffect(internetStatus) {
        if (internetStatus is StatusInternet.StatusOff) {
            snackbarHostState.showSnackbar(
                message = offlineMessage,
                duration = SnackbarDuration.Short
            )
        }
    }

    // Keeps the list at the bottom: animated for a new message, immediate while text is arriving
    LaunchedEffect(messages.size, lastMessageLength) {
        if (messages.isEmpty() || listState.isScrollInProgress)     // listState.isScrollInProgress -> User is scrolling
            return@LaunchedEffect

        if (isReceiving) {
            withFrameNanos { }      // waits for the new text to be laid out
            listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1)
        } else {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        modifier = modifier,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = { TopBarBanner(title ?: stringResource(R.string.app_name), onNavigateBack) } ,
        bottomBar = {
            Column {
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
                    sendEnabled = (status is ChatStatus.Idle) && (internetStatus is StatusInternet.StatusOn) && (editingId == null),
                    onSend = {
                        if (inputText.isNotBlank()) {
                            selectedId = null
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
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            if (messages.isEmpty()) {
                EmptyChatPlaceholder(modifier = Modifier.align(Alignment.Center))
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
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
                    }
                    else if (message.sender == Role.USER) {
                        val canAct = (status is ChatStatus.Idle) && (editingId == null) && (internetStatus is StatusInternet.StatusOn)

                        val actions = if (canAct) listOf(
                            MessageAction(Icons.Outlined.Edit, R.string.message_edit_button_desc) {
                                selectedId = null
                                editText = message.text
                                editingId = message.id
                            }
                        ) else emptyList()

                        val onClick: (() -> Unit)? = if (canAct) {
                            { selectedId = if (selectedId == message.id) null else message.id }
                        } else null

                        UserBubble(
                            message = message,
                            actions = actions,
                            actionsVisible = canAct && selectedId == message.id,
                            onClick = onClick
                        )
                    }
                    else {
                        ModelBubble(
                            message = message,
                            isReceiving = isReceiving && message.id == messages.last().id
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
            title = "Chat preview",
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
            title = "Chat loading preview",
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
            title = "Chat error preview",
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