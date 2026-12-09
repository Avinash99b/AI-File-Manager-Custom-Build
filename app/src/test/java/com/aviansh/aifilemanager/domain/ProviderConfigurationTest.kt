package com.aviansh.aifilemanager.domain

import com.aviansh.aifilemanager.domain.agent.AgentEngine
import com.aviansh.aifilemanager.domain.agent.extractJsonObject
import com.aviansh.aifilemanager.domain.ai.LLMGenerationResponse
import com.aviansh.aifilemanager.domain.ai.LLMProvider
import com.aviansh.aifilemanager.domain.ai.LLMRequest
import com.aviansh.aifilemanager.domain.ai.LLMStreamEvent
import com.aviansh.aifilemanager.domain.ai.ProviderKind
import com.aviansh.aifilemanager.domain.ai.ThinkingLevel
import com.aviansh.aifilemanager.domain.ai.providers.OpenAICompatibleProvider
import com.aviansh.aifilemanager.domain.data.ChatLmMessage
import com.aviansh.aifilemanager.domain.prefs.GeminiPreferences
import com.aviansh.aifilemanager.domain.repository.GeminiModelRepository
import com.aviansh.aifilemanager.domain.security.InMemorySecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ProviderConfigurationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var secretStore: InMemorySecretStore

    private fun repository(): GeminiModelRepository {
        val context = RuntimeEnvironment.getApplication()
        secretStore = InMemorySecretStore()
        return GeminiModelRepository(GeminiPreferences(context), secretStore)
    }

    /** Clears state left behind by other tests so "nothing configured" assertions hold. */
    private suspend fun reset(repo: GeminiModelRepository) {
        repo.clear()
        repo.clearOpenAiConfig()
        repo.setActiveProviderKind(ProviderKind.GEMINI)
    }

    // ------------------------------------------------------- JSON extraction

    @Test
    fun testExtractJsonObject_stripsFencesAndProse() {
        val wrapped = """
            Sure! Here is the plan:
            ```json
            {"type":"final_plan","actionable":false,"explanation":"ok"}
            ```
            Hope that helps!
        """.trimIndent()

        assertEquals(
            """{"type":"final_plan","actionable":false,"explanation":"ok"}""",
            extractJsonObject(wrapped)
        )
    }

    @Test
    fun testExtractJsonObject_ignoresBracesInsideStrings() {
        val raw = """{"type":"final_plan","explanation":"use {these} braces","z":1}"""
        assertEquals(raw, extractJsonObject(raw))
    }

    @Test
    fun testExtractJsonObject_returnsNullForMalformedInput() {
        assertNull(extractJsonObject("{ malformed json ..."))
        assertNull(extractJsonObject("Just chatting, no JSON response"))
        assertNull(extractJsonObject(""))
    }

    // ------------------------------------------------------ base url handling

    @Test
    fun testNormalizeBaseUrl_appendsV1ExactlyOnce() {
        assertEquals(
            "https://my-host:8000/v1",
            OpenAICompatibleProvider.normalizeBaseUrl("https://my-host:8000/")
        )
        assertEquals(
            "https://my-host:8000/v1",
            OpenAICompatibleProvider.normalizeBaseUrl("https://my-host:8000")
        )
        assertEquals(
            "https://my-host:8000/v1",
            OpenAICompatibleProvider.normalizeBaseUrl("https://my-host:8000/v1/")
        )
        assertEquals(
            OpenAICompatibleProvider.DEFAULT_BASE_URL,
            OpenAICompatibleProvider.normalizeBaseUrl("   ")
        )
    }

    @Test
    fun testParseModelIds_supportsOpenAiAndGatewayShapes() {
        val provider = OpenAICompatibleProvider(apiKey = "", modelName = "m")

        val openAiShape = JSONObject("""{"data":[{"id":"gpt-4o"},{"id":"o3-mini"}]}""")
        assertEquals(listOf("gpt-4o", "o3-mini"), provider.parseModelIds(openAiShape))

        val gatewayShape = JSONObject("""{"models":[{"name":"llama-3.1-70b"}]}""")
        assertEquals(listOf("llama-3.1-70b"), provider.parseModelIds(gatewayShape))

        assertEquals(emptyList<String>(), provider.parseModelIds(JSONObject("{}")))
    }

    @Test
    fun testThinkingLevelMapping() {
        assertNull(ThinkingLevel.OFF.reasoningEffort)
        assertEquals("low", ThinkingLevel.LOW.reasoningEffort)
        assertEquals("medium", ThinkingLevel.MEDIUM.reasoningEffort)
        assertEquals("high", ThinkingLevel.HIGH.reasoningEffort)

        assertEquals(ThinkingLevel.HIGH, ThinkingLevel.fromStorage("high"))
        assertEquals(ThinkingLevel.LOW, ThinkingLevel.fromStorage("LOW"))
        // Unknown / missing values must fall back safely instead of throwing.
        assertEquals(ThinkingLevel.OFF, ThinkingLevel.fromStorage(null))
        assertEquals(ThinkingLevel.OFF, ThinkingLevel.fromStorage("nonsense"))
    }

    // --------------------------------------------------- repository selection

    @Test
    fun testOpenAiConfigRoundTripAndProviderSelection() = runBlocking {
        val repo = repository()
        reset(repo)

        // Nothing configured yet: Gemini is the default and has no key.
        assertEquals(ProviderKind.GEMINI, repo.getActiveProviderKind())
        assertNull(repo.getProvider())

        repo.saveOpenAiConfig(
            baseUrl = "https://openrouter.ai/api/v1/",
            modelName = "deepseek/deepseek-r1",
            thinkingLevel = ThinkingLevel.HIGH,
            apiKey = "sk-test-123"
        )

        // Saving the endpoint activates it.
        assertEquals(ProviderKind.OPENAI_COMPATIBLE, repo.getActiveProviderKind())

        val config = repo.getOpenAiConfig()
        assertEquals("https://openrouter.ai/api/v1/", config.baseUrl)
        assertEquals("deepseek/deepseek-r1", config.modelName)
        assertEquals(ThinkingLevel.HIGH, config.thinkingLevel)
        assertTrue(config.hasApiKey)

        // The key must be encrypted through the secret store, never stored in plaintext.
        assertEquals(
            "sk-test-123",
            secretStore.getSecret(GeminiModelRepository.SECRET_KEY_OPENAI_API_KEY)
        )

        val provider = repo.getActiveProvider()
        assertNotNull(provider)
        assertTrue(provider is OpenAICompatibleProvider)
    }

    @Test
    fun testOpenAiProviderIsNullWhenNoModelChosen() = runBlocking {
        val repo = repository()
        reset(repo)
        repo.setActiveProviderKind(ProviderKind.OPENAI_COMPATIBLE)
        assertNull("An endpoint with no model must not resolve to a provider", repo.getActiveProvider())
    }

    @Test
    fun testClearOpenAiConfigLeavesGeminiUntouched() = runBlocking {
        val repo = repository()
        reset(repo)
        repo.save(apiKey = "gemini-key", modelName = "gemini-2.5-pro")
        repo.saveOpenAiConfig("https://api.openai.com/v1", "gpt-4o", ThinkingLevel.OFF, "sk-abc")

        repo.clearOpenAiConfig()

        assertNull(repo.getOpenAiApiKey())
        // Gemini must still be usable after deleting only the endpoint config.
        assertEquals("gemini-key", repo.getApiKey())
        assertEquals("gemini-2.5-pro", repo.getModelName())
        // And the active selection must not dangle on a deleted provider.
        assertEquals(ProviderKind.GEMINI, repo.getActiveProviderKind())
    }

    // ------------------------------------------------------- agent loop fixes

    @Test
    fun testAgentLoop_recoversWhenModelWrapsJsonInProse() = runBlocking {
        var turn = 0
        val mockLlm = object : LLMProvider {
            override suspend fun generate(
                prompt: String,
                systemPrompt: String?,
                conversation: List<ChatLmMessage>
            ): LLMGenerationResponse {
                turn++
                return if (turn == 1) {
                    LLMGenerationResponse.SUCCESS(
                        """
                        Sure, let me inspect first.
                        ```json
                        {"type":"tool_call","tool":"PythonExecutor","args":"print('hi')"}
                        ```
                        """.trimIndent()
                    )
                } else {
                    LLMGenerationResponse.SUCCESS(
                        """
                        All done.
                        {"type":"final_plan","actionable":false,"explanation":"wrapped in prose"}
                        """.trimIndent()
                    )
                }
            }

            override fun stream(request: LLMRequest): Flow<LLMStreamEvent> = emptyFlow()
            override suspend fun test(): Boolean = true
        }

        val engine = AgentEngine(mockLlm)
        val workspace = tempFolder.newFolder("workspace").absolutePath

        val result = engine.processPrompt("inspect then finish", workspace, emptyList())

        assertTrue("Prose-wrapped JSON must be tolerated by the loop", result.isSuccess)
        assertEquals("The tool turn must execute before the plan turn", 2, turn)
        assertEquals("wrapped in prose", result.getOrNull()?.explanation)
    }

    @Test
    fun testAgentLoop_finalTurnDirectiveLetsModelProducePlan() = runBlocking {
        var turns = 0
        val mockLlm = object : LLMProvider {
            override suspend fun generate(
                prompt: String,
                systemPrompt: String?,
                conversation: List<ChatLmMessage>
            ): LLMGenerationResponse {
                turns++
                // A well-behaved model reacts to the "[... FINAL TURN]" marker the
                // engine appends to the prompt and stops calling tools.
                return if (prompt.contains("FINAL TURN")) {
                    LLMGenerationResponse.SUCCESS(
                        """{"type":"final_plan","actionable":false,"explanation":"finalised on the last turn"}"""
                    )
                } else {
                    LLMGenerationResponse.SUCCESS(
                        """{"type":"tool_call","tool":"PythonExecutor","args":"print(1)"}"""
                    )
                }
            }

            override fun stream(request: LLMRequest): Flow<LLMStreamEvent> = emptyFlow()
            override suspend fun test(): Boolean = true
        }

        val engine = AgentEngine(mockLlm, maxIterations = 3)
        val workspace = tempFolder.newFolder("workspace").absolutePath

        val result = engine.processPrompt("keep gathering context", workspace, emptyList())

        assertTrue("Loop must end with a plan when told to finalise", result.isSuccess)
        assertEquals("The configured budget must be respected exactly", 3, turns)
        assertEquals("finalised on the last turn", result.getOrNull()?.explanation)
    }

    @Test
    fun testAgentLoop_stubbornToolCallerFailsWithClearReason() = runBlocking {
        var turns = 0
        val mockLlm = object : LLMProvider {
            override suspend fun generate(
                prompt: String,
                systemPrompt: String?,
                conversation: List<ChatLmMessage>
            ): LLMGenerationResponse {
                turns++
                // Ignores every instruction and keeps requesting tools.
                return LLMGenerationResponse.SUCCESS(
                    """{"type":"tool_call","tool":"PythonExecutor","args":"print(1)"}"""
                )
            }

            override fun stream(request: LLMRequest): Flow<LLMStreamEvent> = emptyFlow()
            override suspend fun test(): Boolean = true
        }

        val engine = AgentEngine(mockLlm, maxIterations = 3)
        val workspace = tempFolder.newFolder("workspace").absolutePath

        val result = engine.processPrompt("never stop", workspace, emptyList())

        assertFalse("A model that never finalises must fail instead of looping", result.isSuccess)
        assertEquals("The loop must stop at the budget", 3, turns)

        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue(
            "Failure must explain the final-turn refusal, was: $message",
            message.contains("final") && message.contains("tool call")
        )
    }
}
