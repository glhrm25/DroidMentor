package com.example.droidmentor.data.services.chat

import kotlinx.coroutines.flow.Flow

/**
 * Contract defining communication with an AI chat generation service.
 *
 * Abstracts the underlying transport and provider implementation (such as [GeminiApiService]
 * or [com.example.droidmentor.data.services.chat.fakes.FakeGeminiApiService]) so the presentation layer can consume streaming text responses
 * uniformly.
 */
interface ChatAPIService {
    /**
     * Streams incremental text chunks generated in response to the given conversation [history].
     *
     * Implementations return a cold [Flow] that emits text fragments as they become available
     * and throws domain-specific exceptions (such as [ChatException] subtypes) if the request
     * fails, is blocked, or times out.
     *
     * @param history Ordered list of [Content] turns representing the conversation context.
     * @return A cold [Flow] emitting incremental response text chunks.
     */
    fun generateContentStream(history: List<Content>): Flow<String>
}