package com.example.droidmentor.data.services.chat

import com.example.droidmentor.R
import com.example.droidmentor.data.model.chat.BlockedRequestException
import com.example.droidmentor.data.model.chat.ChatException
import com.example.droidmentor.data.model.chat.MissingApiKeyException
import com.example.droidmentor.data.model.chat.NoConnectivityException
import com.example.droidmentor.data.model.chat.ParsingException
import com.example.droidmentor.data.model.chat.RateLimitExceededException
import com.example.droidmentor.data.model.chat.RequestTimeoutException
import com.example.droidmentor.data.model.chat.ResponseTruncatedException
import com.example.droidmentor.data.model.chat.UnexpectedChatException
import com.example.droidmentor.preferences.PreferencesRepository
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.sse.SSEClientException
import io.ktor.client.plugins.sse.sse
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.serialization.SerializationException
import java.io.IOException
import java.util.concurrent.CancellationException

/**
 * Implementation of [ChatAPIService] that communicates with the Google Gemini REST API
 * using Server-Sent Events (SSE) to stream generated responses.
 *
 * Retrieves the user's API key from [preferencesRepository] on each request, posts the
 * conversation history to [API_URL] via [client], parses incoming JSON chunks into domain
 * text fragments, and maps network, serialization, or API policy errors into [ChatException]
 * subtypes.
 *
 * @property client Configured Ktor [HttpClient] with SSE and content negotiation support.
 * @property preferencesRepository Repository used to retrieve the stored Gemini API key.
 */
class GeminiApiService(
    private val client: HttpClient,
    private val preferencesRepository: PreferencesRepository
): ChatAPIService {

    /**
     * Streams generated response text chunks from the Gemini API for the given conversation [history].
     *
     * Validates that a non-blank API key exists before opening an SSE POST session to [API_URL].
     * Each non-empty event payload is deserialized into a [GeminiResponse]:
     * - Emits concatenated text parts from the first candidate whenever available.
     * - Throws [MissingApiKeyException] if no valid API key is configured.
     * - Throws [ParsingException] if an SSE payload cannot be deserialized.
     * - Throws [BlockedRequestException] if the prompt or response is blocked by safety/policy filters.
     * - Throws [ResponseTruncatedException] if generation stops due to `MAX_TOKENS`.
     * - Maps underlying transport and timeout failures into [RequestTimeoutException],
     * [NoConnectivityException], or [UnexpectedChatException], while propagating [CancellationException].
     *
     * @param history Ordered list of [Content] turns representing the conversation context.
     * @return A cold [Flow] emitting incremental text chunks as they arrive from the model.
     */
    override fun generateContentStream(history: List<Content>): Flow<String> =
        flow {
            val apiKey = preferencesRepository.apiKey
                .first()
                ?.takeIf { it.isNotBlank() }
                ?: throw MissingApiKeyException(
                    message = R.string.active_chat_missing_key_message.toString()
                )

            val requestBody = GeminiRequest(contents = history)

            client.sse(
                urlString = API_URL,
                request = {
                    method = HttpMethod.Post
                    setBody(requestBody)
                    header("x-goog-api-key", apiKey)
                    contentType(ContentType.Application.Json)
                }
            ) {
                // incoming events flow
                incoming.collect { event ->
                    val jsonString = event.data
                    if (!jsonString.isNullOrBlank()) {
                        val response = try {
                            geminiJson.decodeFromString<GeminiResponse>(jsonString)
                        } catch (e: SerializationException) {
                            throw ParsingException(e.message, e)
                        }

                        response.promptFeedback?.blockReason?.let { blockReason ->
                            throw BlockedRequestException(message = blockReason)
                        }

                        val candidate = response.candidates?.firstOrNull()
                        val text = candidate?.content?.parts?.joinToString("") { it.text }

                        if (!text.isNullOrEmpty()) {        // Events with no text (e.g. only metadata or finishReason) are skipped
                            emit(text)
                        }

                        candidate?.finishReason
                            ?.takeIf { it != "STOP" }       // "Stop" means the request stopped naturally
                            ?.let {
                                throw if (it == "MAX_TOKENS") ResponseTruncatedException(message = it)
                                else BlockedRequestException(message = it)
                            }
                    }
                }
            }
        }.catch { e ->
            throw when(e) {
                is ChatException, is CancellationException -> e
                is SSEClientException -> {
                    // 1. Apanhar o Código HTTP
                    val statusCode = e.response?.status?.value

                    // 2. Traduzir o número para uma Exception do vosso projeto
                    when (statusCode) {
                        429 -> RateLimitExceededException("Demasiados pedidos!")
                        in 500..599 -> UnexpectedChatException("Erro no servidor da Google ($statusCode).")

                        else -> UnexpectedChatException("Erro HTTP não tratado: $statusCode")
                    }
                }
                is HttpRequestTimeoutException -> RequestTimeoutException(e.message, e)
                is IOException -> NoConnectivityException(e.message, e)
                else -> UnexpectedChatException(e.message, e)
            }
        }
}
