package com.example.droidmentor.data.services.chat.fakes

import com.example.droidmentor.data.services.chat.ChatAPIService
import com.example.droidmentor.data.services.chat.Content
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds


class FakeChatAPIService : ChatAPIService {

    override fun generateContentStream(history: List<Content>): Flow<String> = flow {
        val reply = "Esta é uma resposta simulada do mentor. " +
                "Serve para testar a animação, o scroll e o estado da UI sem gastar pedidos à API. " +
                "Recebeste ${history.size} mensagem(ns) no histórico."

        // Irregular chunks, like the real API
        delay(5.seconds)
        reply.chunked(8).forEach {
            delay(Random.nextLong(20, 300))
            emit(it)
        }
    }
}