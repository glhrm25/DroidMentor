package com.example.droidmentor.chat

import com.example.droidmentor.data.services.chat.ChatAPIService
import com.example.droidmentor.data.services.chat.Content
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow


class TestableFakeChatAPIService : ChatAPIService {

    var behavior: (List<Content>) -> Flow<String> = { emptyFlow() }

    /** Histories received, to verify what the ViewModel sent. */
    val receivedHistories = mutableListOf<List<Content>>()

    override fun generateContentStream(history: List<Content>): Flow<String> {
        receivedHistories += history
        return behavior(history)
    }

    fun respondsWith(vararg chunks: String) {
        behavior = { flow { chunks.forEach { emit(it) } } }
    }

    fun failsWith(error: Throwable) {
        behavior = { flow { throw error } }
    }

    fun respondsThenFails(vararg chunks: String, error: Throwable) {
        behavior = { flow { chunks.forEach { emit(it) }; throw error } }
    }

    /** Emits the chunks and then stays suspended until [gate] is completed (or the job is cancelled). */
    fun suspendsAfter(vararg chunks: String, gate: CompletableDeferred<Unit>) {
        behavior = { flow { chunks.forEach { emit(it) }; gate.await(); } }
    }
}