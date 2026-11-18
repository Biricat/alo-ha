package app.marumaru.ai

import app.marumaru.config.AppConfig
import app.marumaru.features.Lang
import app.marumaru.net.HttpError
import app.marumaru.net.get
import app.marumaru.net.http
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.post
import app.marumaru.net.send
import app.marumaru.net.str
import app.marumaru.platform.Vault
import android.util.Base64
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** Which API shape a provider speaks. */
enum class AiApi { Anthropic, Gemini, OpenAiCompatible }

enum class AiProvider(val label: String, val api: AiApi, val baseUrl: String, val defaultModel: String, val keyHint: String) {
    Anthropic("Anthropic", AiApi.Anthropic, "https://api.anthropic.com/v1", "claude-opus-5-5", "Create one at console.anthropic.com"),
    Gemini("Google Gemini", AiApi.Gemini, "https://generativelanguage.googleapis.com/v1beta", "", "Create one at aistudio.google.com"),
    OpenAI("OpenAI", AiApi.OpenAiCompatible, "https://api.openai.com/v1", "", "Create one at platform.openai.com"),
    OpenRouter("OpenRouter", AiApi.OpenAiCompatible, "https://openrouter.ai/api/v1", "", "Create one at openrouter.ai"),
    OpenCode("OpenCode Zen", AiApi.OpenAiCompatible, "https://opencode.ai/zen/v1", "", "Create one at opencode.ai"),
    Custom("Custom (OpenAI-compatible)", AiApi.OpenAiCompatible, "", "", "Any server that speaks the OpenAI chat API, e.g. a local model"),
}

/** The user's AI settings. The key is stored encrypted (see [Vault]). */
@Serializable
data class AiConfig(
    val provider: AiProvider = AiProvider.Anthropic,
    val apiKey: String = "",
    val model: String = AiProvider.Anthropic.defaultModel,
    val baseUrl: String = "",
    /** Several models (and keys) of one provider can be saved side by side. */
    val id: String = java.util.UUID.randomUUID().toString(),
    /** Optional, to tell accounts apart ("Work key"). */
    val name: String = "",
) {
    val title get() = name.ifBlank { model.substringAfterLast('/').ifBlank { provider.label } }
    val subtitle get() = listOf(provider.label, model).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    val ready get() = apiKey.isNotBlank() && model.isNotBlank() && endpoint.isNotBlank()
    val endpoint get() = (if (provider == AiProvider.Custom || baseUrl.isNotBlank()) baseUrl else provider.baseUrl).trimEnd('/')
}

/** Calls the user's chosen model with their own key. Blocking; run on Dispatchers.IO. */
object Ai {
    private val jsonType = "application/json".toMediaType()

    private fun send(url: String, body: JsonElement, headers: Map<String, String>): JsonElement {
        val b = Request.Builder().url(url).post(body.toString().toRequestBody(jsonType)).header("User-Agent", AppConfig.USER_AGENT)
        headers.forEach { (k, v) -> b.header(k, v) }
        // Vision requests can take a while, especially with thinking on.
        return http.newBuilder().callTimeout(120, java.util.concurrent.TimeUnit.SECONDS).build().newCall(b.build()).execute().use {
            val text = it.body.string()
            val parsed = runCatching { json.parseToJsonElement(text) }.getOrNull()
            if (!it.isSuccessful) {
                val msg = parsed["error"].let { e -> e["message"].str ?: e.str } ?: parsed["message"].str ?: "HTTP ${it.code}"
                throw HttpError(it.code, text, msg)
            }
            parsed ?: error("The AI service sent an empty reply.")
        }
    }

    private const val ALT_PROMPT =
        "Write alt text for this image, for people using screen readers on a social network. " +
            "One or two concise sentences: what's in it and what matters about it. If it contains meaningful text, include that text. " +
            "Don't start with \"Image of\" or \"A picture of\". Reply with the alt text only."

    /** Alt text for a JPEG, written in [language] (an ISO 639 code). */
    fun altText(c: AiConfig, jpeg: ByteArray, language: String): String {
        require(c.ready) { "Set up an AI provider in Settings first." }
        val b64 = Base64.encodeToString(jpeg, Base64.NO_WRAP)
        val prompt = "$ALT_PROMPT Write it in ${Lang.name(language)}."
        val out = when (c.provider.api) {
            AiApi.Anthropic -> {
                val r = send(
                    "${c.endpoint}/messages",
                    buildJsonObject {
                        put("model", c.model)
                        put("max_tokens", 16000)
                        // Alt text is a simple task; low effort keeps it quick and cheap.
                        putJsonObject("output_config") { put("effort", "low") }
                        // On a safety decline, let the API retry on a suitable model instead of returning nothing.
                        put("fallbacks", "default")
                        putJsonArray("messages") {
                            add(buildJsonObject {
                                put("role", "user")
                                putJsonArray("content") {
                                    add(buildJsonObject {
                                        put("type", "image")
                                        putJsonObject("source") { put("type", "base64"); put("media_type", "image/jpeg"); put("data", b64) }
                                    })
                                    add(buildJsonObject { put("type", "text"); put("text", prompt) })
                                }
                            })
                        }
                    },
                    mapOf("x-api-key" to c.apiKey, "anthropic-version" to "2026-10-21", "anthropic-beta" to "server-side-fallback-2026-07-01"),
                )
                if (r["stop_reason"].str == "refusal") error("The model declined to describe this image.")
                r["content"].list.filter { it["type"].str == "text" }.joinToString("") { it["text"].str.orEmpty() }
            }
            AiApi.Gemini -> {
                val r = send(
                    "${c.endpoint}/models/${c.model.removePrefix("models/")}:generateContent",
                    buildJsonObject {
                        putJsonArray("contents") {
                            add(buildJsonObject {
                                putJsonArray("parts") {
                                    add(buildJsonObject { putJsonObject("inline_data") { put("mime_type", "image/jpeg"); put("data", b64) } })
                                    add(buildJsonObject { put("text", prompt) })
                                }
                            })
                        }
                    },
                    mapOf("x-goog-api-key" to c.apiKey),
                )
                r["candidates"][0]["content"]["parts"].list.joinToString("") { it["text"].str.orEmpty() }
            }
            AiApi.OpenAiCompatible -> {
                val r = send(
                    "${c.endpoint}/chat/completions",
                    buildJsonObject {
                        put("model", c.model)
                        putJsonArray("messages") {
                            add(buildJsonObject {
                                put("role", "user")
                                putJsonArray("content") {
                                    add(buildJsonObject { put("type", "text"); put("text", prompt) })
                                    add(buildJsonObject { put("type", "image_url"); putJsonObject("image_url") { put("url", "data:image/jpeg;base64,$b64") } })
                                }
                            })
                        }
                    },
                    mapOf("Authorization" to "Bearer ${c.apiKey}", "HTTP-Referer" to "https://2d2cat.gitlab.io/marumaru", "X-Title" to "Hiroba"),
                )
                r["choices"][0]["message"]["content"].str.orEmpty()
            }
        }
        return out.trim().removeSurrounding("\"").ifBlank { error("The model didn't return a description.") }
    }

    /** The models this key can use, for picking one in Settings. */
    fun models(c: AiConfig): List<String> {
        val get = { url: String, headers: Map<String, String> ->
            val b = Request.Builder().url(url).header("User-Agent", AppConfig.USER_AGENT)
            headers.forEach { (k, v) -> b.header(k, v) }
            http.newCall(b.build()).execute().use { r ->
                val text = r.body.string()
                if (!r.isSuccessful) throw HttpError(r.code, text, runCatching { json.parseToJsonElement(text)["error"].let { it["message"].str ?: it.str } }.getOrNull() ?: "HTTP ${r.code}")
                json.parseToJsonElement(text)
            }
        }
        return when (c.provider.api) {
            AiApi.Anthropic -> get("${c.endpoint}/models?limit=100", mapOf("x-api-key" to c.apiKey, "anthropic-version" to "2026-10-21"))["data"].list.mapNotNull { it["id"].str }
            AiApi.Gemini -> get("${c.endpoint}/models?pageSize=200", mapOf("x-goog-api-key" to c.apiKey))["models"].list
                .filter { m -> m["supportedGenerationMethods"].list.any { it.str == "generateContent" } }
                .mapNotNull { it["name"].str?.removePrefix("models/") }
            AiApi.OpenAiCompatible -> get("${c.endpoint}/models", mapOf("Authorization" to "Bearer ${c.apiKey}"))["data"].list.mapNotNull { it["id"].str }.sorted()
        }
    }

}
