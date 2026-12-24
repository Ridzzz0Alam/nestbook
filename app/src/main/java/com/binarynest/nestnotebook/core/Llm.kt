package com.binarynest.nestnotebook.core

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

data class LlmMessage(val fromUser: Boolean, val content: String)

data class TokenUsage(val input: Long, val output: Long)

/** [usage] is null when the provider didn't say. */
data class LlmAnswer(val text: String, val usage: TokenUsage?)

/** A provider that is ready to use, with the names under which its requests are counted. */
class ActiveLlm(val provider: ProviderPreset, val model: String, val client: LlmProvider)

/** Roughly three characters make a token; fewer in English, more in other languages. */
fun estimateTokens(text: String): Long = (text.length + 2L) / 3

interface LlmProvider {
    /** Blocks until the whole answer is there. */
    fun complete(system: String, messages: List<LlmMessage>): LlmAnswer
    fun listModels(): List<String>
}

enum class ProviderKind { OPENAI_COMPATIBLE, ANTHROPIC }

enum class ProviderPreset(val label: String, val baseUrl: String, val kind: ProviderKind) {
    OPENROUTER("OpenRouter", "https://openrouter.ai/api/v1", ProviderKind.OPENAI_COMPATIBLE),
    ANTHROPIC("Anthropic", "https://api.anthropic.com/v1", ProviderKind.ANTHROPIC),
    OPENAI("OpenAI", "https://api.openai.com/v1", ProviderKind.OPENAI_COMPATIBLE),
    GEMINI("Gemini", "https://generativelanguage.googleapis.com/v1beta/openai", ProviderKind.OPENAI_COMPATIBLE),
    OLLAMA("Ollama Cloud", "https://ollama.com/v1", ProviderKind.OPENAI_COMPATIBLE),
    DEEPSEEK("DeepSeek", "https://api.deepseek.com", ProviderKind.OPENAI_COMPATIBLE),
    CUSTOM("Other (OpenAI-compatible)", "", ProviderKind.OPENAI_COMPATIBLE);

    fun create(baseUrl: String, apiKey: String, model: String): LlmProvider {
        val base = baseUrl.trim().trimEnd('/')
        return when (kind) {
            ProviderKind.OPENAI_COMPATIBLE -> OpenAiCompatibleProvider(base, apiKey.trim(), model.trim())
            ProviderKind.ANTHROPIC -> AnthropicProvider(base, apiKey.trim(), model.trim())
        }
    }
}

private const val CUT_OFF = "\n\n*(The answer was cut off at the model's length limit.)*"

class OpenAiCompatibleProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
) : LlmProvider {
    private val headers = mapOf("Authorization" to "Bearer $apiKey")

    override fun complete(system: String, messages: List<LlmMessage>): LlmAnswer {
        val request = buildJsonObject {
            put("model", model)
            putJsonArray("messages") {
                addJsonObject {
                    put("role", "system")
                    put("content", system)
                }
                messages.forEach { m ->
                    addJsonObject {
                        put("role", if (m.fromUser) "user" else "assistant")
                        put("content", m.content)
                    }
                }
            }
        }
        val root = parseAnswer(Http.postJson("$baseUrl/chat/completions", headers, request.toString()))
        val choice = root["choices"].arr()?.firstOrNull().obj()
        val content = choice?.get("message").obj()?.get("content")
        val text = content.str() ?: content.arr()?.mapNotNull { it.obj()?.get("text").str() }?.joinToString("")
        if (text.isNullOrBlank()) throw emptyAnswer(root)
        val usage = root["usage"].obj()
        val input = usage?.get("prompt_tokens").num()?.toLong()
        // Gemini's completion_tokens can leave out the thinking tokens, which are charged as output.
        val output = usage?.get("total_tokens").num()?.toLong()?.let { total -> input?.let { total - it } }?.takeIf { it > 0 }
            ?: usage?.get("completion_tokens").num()?.toLong()
        return LlmAnswer(if (choice?.get("finish_reason").str() == "length") text + CUT_OFF else text, tokenUsage(input, output))
    }

    override fun listModels(): List<String> = parseModels(Http.get("$baseUrl/models", headers))
}

class AnthropicProvider(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String,
) : LlmProvider {
    private val headers = mapOf("x-api-key" to apiKey, "anthropic-version" to "2023-06-01")

    override fun complete(system: String, messages: List<LlmMessage>): LlmAnswer {
        val request = buildJsonObject {
            put("model", model)
            put("max_tokens", 8192)
            put("system", system)
            putJsonArray("messages") {
                messages.forEach { m ->
                    addJsonObject {
                        put("role", if (m.fromUser) "user" else "assistant")
                        put("content", m.content)
                    }
                }
            }
        }
        val root = parseAnswer(Http.postJson("$baseUrl/messages", headers, request.toString()))
        val text = root["content"].arr().orEmpty()
            .mapNotNull { it.obj() }
            .filter { it["type"].str() == "text" }
            .joinToString("") { it["text"].str().orEmpty() }
        if (text.isBlank()) throw emptyAnswer(root)
        val usage = root["usage"].obj()
        return LlmAnswer(
            if (root["stop_reason"].str() == "max_tokens") text + CUT_OFF else text,
            tokenUsage(usage?.get("input_tokens").num()?.toLong(), usage?.get("output_tokens").num()?.toLong()),
        )
    }

    override fun listModels(): List<String> = parseModels(Http.get("$baseUrl/models?limit=1000", headers))
}

private fun tokenUsage(input: Long?, output: Long?) = if (input == null || output == null) null else TokenUsage(input, output)

private fun parseAnswer(body: String): JsonObject =
    runCatching { parseJson(body).obj() }.getOrNull()
        ?: throw ApiException(200, "The provider sent an answer this app can't read. Check the base address.")

private fun emptyAnswer(root: JsonObject): ApiException {
    // Some gateways report a failure inside a 200 answer.
    val message = root["error"].obj()?.get("message").str()
    return ApiException(200, message ?: "The model returned an empty answer. Try again or pick another model.")
}

private fun parseModels(body: String): List<String> =
    parseAnswer(body)["data"].arr().orEmpty().mapNotNull { it.obj()?.get("id").str() }.distinct().sorted()
