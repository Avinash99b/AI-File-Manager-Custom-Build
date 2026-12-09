package com.aviansh.aifilemanager.domain.ai.providers

import com.aviansh.aifilemanager.domain.ai.LLMGenerationResponse
import com.aviansh.aifilemanager.domain.ai.LLMProvider
import com.aviansh.aifilemanager.domain.ai.LLMRequest
import com.aviansh.aifilemanager.domain.ai.LLMRole
import com.aviansh.aifilemanager.domain.ai.LLMStreamEvent
import com.aviansh.aifilemanager.domain.ai.ThinkingLevel
import com.aviansh.aifilemanager.domain.data.ChatLmMessage
import com.aviansh.aifilemanager.domain.data.ChatLmRole
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Talks to any server that implements the OpenAI `/chat/completions` contract
 * (OpenAI, OpenRouter, Groq, Together, vLLM, LM Studio, Ollama's /v1 shim, ...).
 *
 * [thinkingLevel] is translated into the standard `reasoning_effort` field. When
 * it is [ThinkingLevel.OFF] the field is omitted entirely, so non-reasoning
 * models and stricter servers see a request body identical to the previous release.
 */
class OpenAICompatibleProvider(
    private val apiKey: String,
    private val modelName: String,
    private val rawBaseUrl: String = DEFAULT_BASE_URL,
    private val timeoutMillis: Int = 30000,
    private val thinkingLevel: ThinkingLevel = ThinkingLevel.OFF
) : LLMProvider {

    companion object {
        const val DEFAULT_BASE_URL = "https://api.openai.com/v1"

        /**
         * Trims trailing slashes and guarantees the `/v1` suffix that every
         * OpenAI-compatible server expects as the root of its REST API.
         */
        fun normalizeBaseUrl(raw: String): String {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return DEFAULT_BASE_URL
            return if (trimmed.endsWith("/v1")) trimmed else "$trimmed/v1"
        }
    }

    private val baseUrl: String = normalizeBaseUrl(rawBaseUrl)

    /** Adds `reasoning_effort` only when the user asked for a thinking budget. */
    private fun JSONObject.applyThinkingLevel() {
        thinkingLevel.reasoningEffort?.let { put("reasoning_effort", it) }
    }

    override suspend fun generate(
        prompt: String,
        systemPrompt: String?,
        conversation: List<ChatLmMessage>
    ): LLMGenerationResponse = withContext(Dispatchers.IO) {
        val messagesArray = JSONArray()

        if (!systemPrompt.isNullOrBlank()) {
            messagesArray.put(JSONObject().apply {
                put("role", "system")
                put("content", systemPrompt)
            })
        }

        conversation.forEach { msg ->
            messagesArray.put(JSONObject().apply {
                put("role", if (msg.role == ChatLmRole.USER) "user" else "assistant")
                put("content", msg.content)
            })
        }

        messagesArray.put(JSONObject().apply {
            put("role", "user")
            put("content", prompt)
        })

        val requestBody = JSONObject().apply {
            put("model", modelName)
            put("messages", messagesArray)
            put("temperature", 0.7)
            put("stream", false)
            applyThinkingLevel()
        }

        try {
            val conn = openConnection("$baseUrl/chat/completions", "POST")
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(requestBody.toString())
                    writer.flush()
                }

                val statusCode = conn.responseCode
                if (statusCode in 200..299) {
                    val responseStr = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val jsonResp = JSONObject(responseStr)
                    val choices = jsonResp.getJSONArray("choices")
                    if (choices.length() > 0) {
                        val content = choices.getJSONObject(0).getJSONObject("message").getString("content")
                        LLMGenerationResponse.SUCCESS(content)
                    } else {
                        LLMGenerationResponse.FAILURE("OpenAI-compatible endpoint returned empty choices")
                    }
                } else {
                    LLMGenerationResponse.FAILURE("HTTP $statusCode Error: ${readErrorBody(conn)}")
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            LLMGenerationResponse.FAILURE("Network error: ${e.message}")
        }
    }

    override fun stream(request: LLMRequest): Flow<LLMStreamEvent> = flow {
        val messagesArray = JSONArray()

        if (!request.systemPrompt.isNullOrBlank()) {
            messagesArray.put(JSONObject().apply {
                put("role", "system")
                put("content", request.systemPrompt)
            })
        }

        request.messages.forEach { msg ->
            val roleStr = when (msg.role) {
                LLMRole.SYSTEM -> "system"
                LLMRole.USER -> "user"
                LLMRole.ASSISTANT -> "assistant"
                LLMRole.TOOL -> "user"
            }
            messagesArray.put(JSONObject().apply {
                put("role", roleStr)
                put("content", msg.content)
            })
        }

        val requestBody = JSONObject().apply {
            put("model", modelName)
            put("messages", messagesArray)
            put("temperature", request.temperature)
            put("stream", true)
            applyThinkingLevel()
        }

        val fullTextBuilder = StringBuilder()

        try {
            val conn = openConnection("$baseUrl/chat/completions", "POST")
            try {
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(requestBody.toString())
                    writer.flush()
                }

                val statusCode = conn.responseCode
                if (statusCode in 200..299) {
                    BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val currentLine = line?.trim() ?: continue
                            if (!currentLine.startsWith("data: ")) continue

                            val data = currentLine.removePrefix("data: ").trim()
                            if (data == "[DONE]") break
                            try {
                                val choices = JSONObject(data).optJSONArray("choices") ?: continue
                                if (choices.length() > 0) {
                                    val delta = choices.getJSONObject(0).optJSONObject("delta")
                                    val text = delta?.optString("content", "") ?: ""
                                    if (text.isNotEmpty()) {
                                        fullTextBuilder.append(text)
                                        emit(LLMStreamEvent.TextDelta(text))
                                    }
                                }
                            } catch (e: Exception) {
                                // Ignore malformed SSE chunk
                            }
                        }
                    }
                    emit(LLMStreamEvent.Completed(fullTextBuilder.toString()))
                } else {
                    emit(
                        LLMStreamEvent.Error(
                            "HTTP $statusCode: ${readErrorBody(conn)}",
                            retryable = statusCode == 429 || statusCode >= 500
                        )
                    )
                }
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            emit(LLMStreamEvent.Error("Streaming connection error: ${e.message}", retryable = true))
        }
    }.flowOn(Dispatchers.IO)

    override suspend fun test(): Boolean = withContext(Dispatchers.IO) {
        try {
            val conn = openConnection("$baseUrl/models", "GET", timeout = 10000)
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Fetches the model ids advertised by the endpoint so the settings screen can
     * offer a picker instead of forcing the user to type an id blind.
     *
     * Supports the OpenAI `{"data":[{"id":...}]}` shape and the `{"models":[...]}`
     * shape returned by several self-hosted gateways.
     */
    suspend fun fetchModels(): List<String> = withContext(Dispatchers.IO) {
        try {
            val conn = openConnection("$baseUrl/models", "GET", timeout = 15000)
            try {
                val statusCode = conn.responseCode
                if (statusCode !in 200..299) {
                    throw IllegalStateException("HTTP $statusCode: ${readErrorBody(conn)}")
                }
                val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                parseModelIds(JSONObject(body))
            } finally {
                conn.disconnect()
            }
        } catch (e: Exception) {
            throw IllegalStateException("Could not fetch models: ${e.message}", e)
        }
    }

    internal fun parseModelIds(json: JSONObject): List<String> {
        val ids = linkedSetOf<String>()

        json.optJSONArray("data")?.let { data ->
            for (i in 0 until data.length()) {
                data.optJSONObject(i)?.optString("id")?.takeIf { it.isNotBlank() }?.let(ids::add)
            }
        }

        if (ids.isEmpty()) {
            json.optJSONArray("models")?.let { models ->
                for (i in 0 until models.length()) {
                    val obj = models.optJSONObject(i) ?: continue
                    val id = obj.optString("id").ifBlank { obj.optString("name") }
                    if (id.isNotBlank()) ids.add(id)
                }
            }
        }

        return ids.sorted()
    }

    private fun openConnection(
        urlString: String,
        method: String,
        timeout: Int = timeoutMillis
    ): HttpURLConnection = (URL(urlString).openConnection() as HttpURLConnection).apply {
        requestMethod = method
        connectTimeout = timeout
        readTimeout = timeout
        if (method == "POST") doOutput = true
        setRequestProperty("Content-Type", "application/json")
        setRequestProperty("Accept", "application/json")
        if (apiKey.isNotBlank()) {
            setRequestProperty("Authorization", "Bearer $apiKey")
        }
    }

    private fun readErrorBody(conn: HttpURLConnection): String =
        conn.errorStream?.bufferedReader()?.use { it.readText() } ?: conn.responseMessage
}
