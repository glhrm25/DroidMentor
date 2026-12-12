package com.example.droidmentor.chat


import androidx.lifecycle.SavedStateHandle
import com.example.droidmentor.data.model.chat.Role
import com.example.droidmentor.networking.FakeNetworkMonitor
import com.example.droidmentor.ui.chat.ActiveChatViewModel
import com.example.droidmentor.ui.chat.ChatStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Replaces Dispatchers.Main (used by viewModelScope), which does not exist in unit tests.
 * A StandardTestDispatcher only runs coroutines when the test advances the virtual time
 * (runCurrent() / advanceUntilIdle()), which makes intermediate states observable.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val testDispatcher: TestDispatcher = StandardTestDispatcher()
) : TestWatcher() {
    override fun starting(description: Description) = Dispatchers.setMain(testDispatcher)
    override fun finished(description: Description) = Dispatchers.resetMain()
}

@OptIn(ExperimentalCoroutinesApi::class)
class ActiveChatTests {

    @get:Rule
    val mainRule = MainDispatcherRule()

    private val api = TestableFakeChatAPIService()
    private val repo = TestableConversationRepository()

    private fun createViewModel(chatId: Long? = null) = ActiveChatViewModel(
        apiService = api,
        conversationRepository = repo,
        networkMonitor = FakeNetworkMonitor(),
        savedStateHandle = SavedStateHandle(
            if (chatId != null) mapOf(ActiveChatViewModel.CHAT_ID_KEY to chatId) else emptyMap()
        )
    )

    // ---- Helpers ----

    private val ActiveChatViewModel.status get() = state.value.status
    private val ActiveChatViewModel.texts get() = state.value.messages.map { it.sender to it.text }
    private fun ActiveChatViewModel.errorDetail() = (status as ChatStatus.Error).detailedMessage

    /** Texts stored in the database for the (single) conversation created in the test. */
    private fun storedTexts() =
        repo.stored(repo.createdConversations.single()).map { it.sender.name to it.text }

    /** Creates a ViewModel, sends a message and leaves it in the Error state (stream failed mid-response). */
    private fun TestScope.viewModelWithPartialReplyError(): ActiveChatViewModel {
        api.respondsThenFails("Par", "cial", error = RuntimeException("boom"))
        val vm = createViewModel()
        vm.sendMessage("Oi")
        advanceUntilIdle()
        assertTrue(vm.status is ChatStatus.Error)
        return vm
    }

    // ---- Initial state ----

    @Test
    fun `chat novo comeca vazio e Idle`() = runTest {
        val vm = createViewModel()
        advanceUntilIdle()

        assertEquals(emptyList<Pair<Role, String>>(), vm.texts)
        assertEquals(ChatStatus.Idle, vm.status)
    }

    @Test
    fun `chat existente carrega o historico guardado`() = runTest {
        repo.seed(1L, Role.USER to "Oi", Role.MODEL to "Ola")

        val vm = createViewModel(chatId = 1L)
        advanceUntilIdle()

        assertEquals(listOf(Role.USER to "Oi", Role.MODEL to "Ola"), vm.texts)
        assertTrue(vm.state.value.messages.all { it.id > 0 })
    }

    // ---- Sending and generating ----

    @Test
    fun `resposta completa fica no estado e na base de dados com o texto inteiro`() = runTest {
        api.respondsWith("Ola", " mundo")
        val vm = createViewModel()

        vm.sendMessage("  Oi  ")
        advanceUntilIdle()

        assertEquals(ChatStatus.Idle, vm.status)
        assertEquals(listOf(Role.USER to "Oi", Role.MODEL to "Ola mundo"), vm.texts)
        assertEquals(listOf("USER" to "Oi", "MODEL" to "Ola mundo"), storedTexts())
    }

    @Test
    fun `o historico enviado a API termina na mensagem do utilizador`() = runTest {
        api.respondsWith("ok")
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()

        val sent = api.receivedHistories.single()
        assertEquals(1, sent.size)
        assertEquals("user", sent.last().role)
        assertEquals("Oi", sent.last().parts.single().text)
    }

    @Test
    fun `varios envios no mesmo chat criam so uma conversa`() = runTest {
        api.respondsWith("ok")
        val vm = createViewModel()

        vm.sendMessage("Um")
        advanceUntilIdle()
        vm.sendMessage("Dois")
        advanceUntilIdle()

        assertEquals(1, repo.createdConversations.size)
        assertEquals(3, api.receivedHistories.last().size)      // Um, ok, Dois
        assertEquals(4, vm.state.value.messages.size)
    }

    @Test
    fun `enviar durante a geracao e ignorado`() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.suspendsAfter("A", gate = gate)
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()
        assertEquals(ChatStatus.Receiving, vm.status)

        vm.sendMessage("Outra")
        advanceUntilIdle()

        assertEquals(1, api.receivedHistories.size)
        assertEquals(2, vm.state.value.messages.size)

        gate.complete(Unit)
        advanceUntilIdle()
        assertEquals(ChatStatus.Idle, vm.status)
    }

    @Test
    fun `dois envios seguidos antes do job correr geram um so pedido`() = runTest {
        api.respondsWith("ok")
        val vm = createViewModel()

        vm.sendMessage("Oi")
        vm.sendMessage("Oi")        // second tap, before the first job even started
        advanceUntilIdle()

        assertEquals(1, api.receivedHistories.size)
        assertEquals(2, vm.state.value.messages.size)
    }

    @Test
    fun `sequencia de estados numa resposta normal`() = runTest {
        api.respondsWith("A", "B")
        val vm = createViewModel()
        val statuses = mutableListOf<ChatStatus>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            vm.state.map { it.status }.distinctUntilChanged().toList(statuses)
        }

        vm.sendMessage("Oi")
        advanceUntilIdle()

        assertEquals(
            listOf(ChatStatus.Idle, ChatStatus.Loading, ChatStatus.Receiving, ChatStatus.Idle),
            statuses
        )
    }

    // ---- Errors ----

    @Test
    fun `erro antes do primeiro chunk deixa so a mensagem do utilizador`() = runTest {
        api.failsWith(RuntimeException("boom"))
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()

        assertTrue(vm.status is ChatStatus.Error)
        assertEquals("boom", vm.errorDetail())
        assertEquals(listOf(Role.USER to "Oi"), vm.texts)
        assertEquals(listOf("USER" to "Oi"), storedTexts())
    }

    @Test
    fun `erro a meio mantem a resposta parcial no estado e na base de dados`() = runTest {
        val vm = viewModelWithPartialReplyError()

        assertEquals(listOf(Role.USER to "Oi", Role.MODEL to "Parcial"), vm.texts)
        assertEquals(listOf("USER" to "Oi", "MODEL" to "Parcial"), storedTexts())
    }

    @Test
    fun `falha a gravar a pergunta mostra erro e nao chama a API`() = runTest {
        repo.addFailure = { RuntimeException("disk full") }
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()

        assertTrue(vm.status is ChatStatus.Error)
        assertTrue(api.receivedHistories.isEmpty())
    }

    @Test
    fun `falha a gravar o primeiro chunk mostra erro sem crashar`() = runTest {
        api.respondsWith("Ola")
        repo.addFailure = { role -> if (role == "MODEL") RuntimeException("disk full") else null }
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()

        assertTrue(vm.status is ChatStatus.Error)
        assertEquals(listOf(Role.USER to "Oi"), vm.texts)
    }

    @Test
    fun `falha na atualizacao final da resposta mostra erro`() = runTest {
        api.respondsWith("Ola", " mundo")
        repo.updateFailure = RuntimeException("db")
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()

        assertTrue(vm.status is ChatStatus.Error)
        assertEquals("db", vm.errorDetail())
        assertEquals("Ola mundo", vm.state.value.messages.last().text)      // still visible
    }

    @Test
    fun `o primeiro erro nao e sobrescrito por um segundo`() = runTest {
        api.respondsThenFails("Par", "cial", error = RuntimeException("stream"))
        repo.updateFailure = RuntimeException("db")
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()

        assertEquals("stream", vm.errorDetail())
    }

    // ---- Cancellation ----

    @Test
    fun `parar a meio volta a Idle e grava o texto parcial`() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.suspendsAfter("A", "B", gate = gate)
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()
        assertEquals(ChatStatus.Receiving, vm.status)

        vm.cancelResponse()
        advanceUntilIdle()

        assertEquals(ChatStatus.Idle, vm.status)
        assertEquals("AB", vm.state.value.messages.last().text)
        // Without withContext(NonCancellable) the database would keep only "A"
        assertEquals(listOf("USER" to "Oi", "MODEL" to "AB"), storedTexts())
    }

    @Test
    fun `parar antes do primeiro chunk volta a Idle sem mensagem do modelo`() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.suspendsAfter(gate = gate)
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()
        assertEquals(ChatStatus.Loading, vm.status)

        vm.cancelResponse()
        advanceUntilIdle()

        assertEquals(ChatStatus.Idle, vm.status)
        assertEquals(listOf(Role.USER to "Oi"), vm.texts)
    }

    @Test
    fun `parar com falha a gravar o parcial acaba em Error`() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.suspendsAfter("A", gate = gate)
        repo.updateFailure = RuntimeException("db")
        val vm = createViewModel()

        vm.sendMessage("Oi")
        advanceUntilIdle()
        vm.cancelResponse()
        advanceUntilIdle()

        assertTrue(vm.status is ChatStatus.Error)
        assertEquals("db", vm.errorDetail())
    }

    // ---- Retry ----

    @Test
    fun `retry depois de erro a meio apaga a parcial do estado e da base de dados`() = runTest {
        val vm = viewModelWithPartialReplyError()

        api.respondsWith("Completa")
        vm.retryLastRequest()
        advanceUntilIdle()

        assertEquals(ChatStatus.Idle, vm.status)
        assertEquals(listOf(Role.USER to "Oi", Role.MODEL to "Completa"), vm.texts)
        assertEquals(listOf("USER" to "Oi", "MODEL" to "Completa"), storedTexts())
        assertEquals(1, api.receivedHistories.last().size)      // history without the partial reply
    }

    @Test
    fun `retry depois de erro antes do primeiro chunk nao apaga nada`() = runTest {
        api.failsWith(RuntimeException("boom"))
        val vm = createViewModel()
        vm.sendMessage("Oi")
        advanceUntilIdle()

        api.respondsWith("ok")
        vm.retryLastRequest()
        advanceUntilIdle()

        assertEquals(listOf(Role.USER to "Oi", Role.MODEL to "ok"), vm.texts)
        assertEquals(listOf("USER" to "Oi", "MODEL" to "ok"), storedTexts())      // user message not duplicated
    }

    @Test
    fun `falha ao apagar a parcial no retry mantem o erro e o estado`() = runTest {
        val vm = viewModelWithPartialReplyError()

        repo.deleteFailure = RuntimeException("del")
        api.respondsWith("Completa")
        vm.retryLastRequest()
        advanceUntilIdle()

        assertTrue(vm.status is ChatStatus.Error)
        assertEquals(2, vm.state.value.messages.size)       // partial still there
        assertEquals(1, api.receivedHistories.size)         // API was not called again
    }

    @Test
    fun `retry fora do estado Error e ignorado`() = runTest {
        api.respondsWith("ok")
        val vm = createViewModel()
        vm.sendMessage("Oi")
        advanceUntilIdle()

        vm.retryLastRequest()
        advanceUntilIdle()

        assertEquals(1, api.receivedHistories.size)
        assertEquals(2, vm.state.value.messages.size)
    }

    @Test
    fun `dois retries seguidos geram um so pedido`() = runTest {
        val vm = viewModelWithPartialReplyError()

        api.respondsWith("ok")
        vm.retryLastRequest()
        vm.retryLastRequest()
        advanceUntilIdle()

        assertEquals(2, api.receivedHistories.size)         // the original + one retry
    }

    // ---- Dismiss ----

    @Test
    fun `dismissError volta a Idle sem mexer nas mensagens`() = runTest {
        val vm = viewModelWithPartialReplyError()
        val before = vm.state.value.messages

        vm.dismissError()

        assertEquals(ChatStatus.Idle, vm.status)
        assertEquals(before, vm.state.value.messages)
    }

    @Test
    fun `dismissError durante a geracao nao altera o estado`() = runTest {
        val gate = CompletableDeferred<Unit>()
        api.suspendsAfter("A", gate = gate)
        val vm = createViewModel()
        vm.sendMessage("Oi")
        advanceUntilIdle()

        vm.dismissError()

        assertEquals(ChatStatus.Receiving, vm.status)
        gate.complete(Unit)
    }

    // ---- Edit ----

    @Test
    fun `editar uma mensagem remove as seguintes e gera nova resposta`() = runTest {
        repo.seed(1L, Role.USER to "u1", Role.MODEL to "m1", Role.USER to "u2", Role.MODEL to "m2")
        val vm = createViewModel(chatId = 1L)
        advanceUntilIdle()
        val old = vm.state.value.messages[2]
        api.respondsWith("nova resposta")

        vm.editMessage(old, "u2 editada")
        advanceUntilIdle()

        val expected = listOf(
            Role.USER to "u1", Role.MODEL to "m1",
            Role.USER to "u2 editada", Role.MODEL to "nova resposta"
        )
        assertEquals(expected, vm.texts)
        assertEquals(expected.map { it.first.name to it.second }, repo.stored(1L).map { it.sender.name to it.text })
        assertEquals(3, api.receivedHistories.single().size)        // u1, m1, u2 editada
    }

    @Test
    fun `editar durante uma geracao ativa e ignorado`() = runTest {
        val gate = CompletableDeferred<Unit>()
        repo.seed(1L, Role.USER to "u1", Role.MODEL to "m1")
        val vm = createViewModel(chatId = 1L)
        advanceUntilIdle()

        api.suspendsAfter("A", gate = gate)
        vm.sendMessage("u2")
        advanceUntilIdle()
        assertEquals(ChatStatus.Receiving, vm.status)

        val firstMsg = vm.state.value.messages.first()
        vm.editMessage(firstMsg, "u1 editada")
        advanceUntilIdle()

        assertEquals(1, api.receivedHistories.size)
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun `falha ao apagar mensagens antigas na edicao mostra erro e mantem historico intacto`() = runTest {
        repo.seed(1L, Role.USER to "u1", Role.MODEL to "m1")
        val vm = createViewModel(chatId = 1L)
        advanceUntilIdle()
        val old = vm.state.value.messages.first()

        repo.deleteFailure = RuntimeException("db delete error")
        api.respondsWith("nova")
        vm.editMessage(old, "u1 editada")
        advanceUntilIdle()

        assertTrue(vm.status is ChatStatus.Error)
        assertEquals("db delete error", vm.errorDetail())
        assertEquals(listOf(Role.USER to "u1", Role.MODEL to "m1"), vm.texts)
        assertTrue(api.receivedHistories.isEmpty())
    }

    @Test
    fun `leaveConversation closes the active session and then calls back`() = runTest {
        // Arrange
        val id = repo.createConversation("Open")
        val vm = createViewModel(chatId = id)
        var left = false

        // Act
        vm.leaveChat { left = true }
        advanceUntilIdle()

        // Assert
        assertTrue(left)
        assertNull(repo.getActiveConversation())
    }
}