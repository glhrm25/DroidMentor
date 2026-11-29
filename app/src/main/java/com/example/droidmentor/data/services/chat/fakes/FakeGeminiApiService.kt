package com.example.droidmentor.data.services.chat.fakes

import com.example.droidmentor.data.services.chat.ChatAPIService
import com.example.droidmentor.data.services.chat.Content
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.delay
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds

/**
 * Fake implementation of [ChatAPIService] used for UI previews, manual testing, and offline development
 * without consuming real Gemini API quota.
 *
 * Simulates an initial network/processing latency followed by irregular streaming text chunks
 * to exercise loading indicators, auto-scrolling, and incremental UI state updates.
 */
class FakeGeminiApiService : ChatAPIService {

    /**
     * Returns a cold [Flow] that simulates a streaming response from the mentor based on [history].
     *
     * Waits 5 seconds to simulate initial model latency ([ChatStatus.Loading]), then splits a canned
     * reply containing the number of messages in [history] into 8-character chunks emitted at random
     * intervals between 20 ms and 300 ms ([ChatStatus.Receiving]).
     *
     * @param history Ordered list of [Content] turns representing the current conversation context.
     * @return A cold [Flow] emitting simulated response chunks over time.
     */
    override fun generateContentStream(history: List<Content>): Flow<String> = flow {
        val reply = "Esta é uma resposta simulada do mentor. " +
                "Serve para testar a animação, o scroll e o estado da UI sem gastar pedidos à API. " +
                "- Recebeste **${history.size} mensagem(ns)** no histórico."

        // Irregular chunks, like the real API
        delay(5.seconds)
        reply.chunked(8).forEach {
            delay(Random.nextLong(20, 300))
            emit(it)
        }
    }
}