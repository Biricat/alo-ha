package app.marumaru

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/** Which API shape a provider speaks; [OnDevice] runs on the phone itself (no key, nothing sent). */
enum class AiApi { Anthropic, Gemini, OpenAiCompatible, OnDevice }

/**
 * AI providers, in the order they're offered and fallen back to: on the device first, then Gemini, Anthropic, OpenAI,
 * then the open models. [removed] ones are no longer offered, but saved ones keep working and stay editable (dropping
 * them from the enum would make the saved list fail to load and lose every key). Names are saved: never rename.
 */
enum class AiProvider(val label: String, val api: AiApi, val baseUrl: String, val defaultModel: String, val keyHint: String, val removed: Boolean = false) {
    OnDevice("On this phone", AiApi.OnDevice, "", "on-device", ""),
    Gemini("Google Gemini", AiApi.Gemini, "https://generativelanguage.googleapis.com/v1beta", "", "Create one at aistudio.google.com"),
    Anthropic("Anthropic", AiApi.Anthropic, "https://api.anthropic.com/v1", "claude-opus-5-5", "Create one at console.anthropic.com"),
    OpenAI("OpenAI", AiApi.OpenAiCompatible, "https://api.openai.com/v1", "", "Create one at platform.openai.com"),
    OpenRouter("OpenRouter", AiApi.OpenAiCompatible, "https://openrouter.ai/api/v1", "", "Create one at openrouter.ai"),
    Mistral("Mistral", AiApi.OpenAiCompatible, "https://api.mistral.ai/v1", "", "Create one at console.mistral.ai"),
    OpenCode("OpenCode Zen", AiApi.OpenAiCompatible, "https://opencode.ai/zen/v1", "", "Create one at opencode.ai", removed = true),
    Custom("Custom (OpenAI-compatible)", AiApi.OpenAiCompatible, "", "", "Any server that speaks the OpenAI chat API, e.g. a local model", removed = true),
    ;

    companion object {
        /** What the picker offers for a new model (on-device is added by itself where the phone has it). */
        val offered get() = entries.filter { !it.removed && it.api != AiApi.OnDevice }
    }
}

/** The user's AI settings. The key is stored encrypted (see [Vault]). */
@Serializable
data class AiConfig(
    val provider: AiProvider = AiProvider.Anthropic,
    val apiKey: String = "",
    val model: String = AiProvider.Anthropic.defaultModel,
    val baseUrl: String = "",
    /** Several models (and keys) of one provider can be saved side by side. */
    val id: String = kotlin.uuid.Uuid.random().toString(),
    /** Optional, to tell accounts apart ("Work key"). */
    val name: String = "",
) {
    val title get() = name.ifBlank { model.substringAfterLast('/').ifBlank { provider.label } }
    val subtitle get() = listOf(provider.label, model).filter { it.isNotBlank() }.distinct().joinToString(" · ")
    /** Set up and usable: a key and model, or for on-device, available on this phone. */
    val ready get() = if (provider.api == AiApi.OnDevice) OnDevice.describesImages else apiKey.isNotBlank() && model.isNotBlank() && endpoint.isNotBlank()
    val endpoint get() = (if (provider == AiProvider.Custom || baseUrl.isNotBlank()) baseUrl else provider.baseUrl).trimEnd('/')
}

/** Calls the user's chosen model with their own key, or the one on the phone. */
object Ai {
    /** The phone's own model, with a fixed id; offered (first) only where [OnDevice.describesImages]. */
    val onDevice = AiConfig(provider = AiProvider.OnDevice, model = AiProvider.OnDevice.defaultModel, id = "on-device", name = AiProvider.OnDevice.label)

    private suspend fun send(url: String, body: JsonElement, headers: Map<String, String>): JsonElement {
        // Vision requests can take a while, especially with thinking on.
        val r = request(Req(url).post(jsonBody(body)).apply { headers.forEach { (k, v) -> header(k, v) }; timeoutMillis = AppConfig.AI_TIMEOUT_MS })
        val parsed = runCatching { json.parseToJsonElement(r.body) }.getOrNull()
        if (!r.ok) throw HttpError(r.code, r.body, parsed["error"].let { e -> e["message"].str ?: e.str } ?: parsed["message"].str ?: "HTTP ${r.code}")
        return parsed ?: error("The AI service sent an empty reply.")
    }

    private const val ALT_PROMPT =
        "Write alt text for this image, for people using screen readers on a social network. " +
            "One or two concise sentences: what's in it and what matters about it. If it contains meaningful text, include that text. " +
            "Don't start with \"Image of\" or \"A picture of\". Reply with the alt text only."

    /** Alt text for a JPEG, written in [language] (an ISO 639 code). */
    suspend fun altText(c: AiConfig, jpeg: ByteArray, language: String): String {
        require(c.ready) { "Set up an AI provider in Settings first." }
        if (c.provider.api == AiApi.OnDevice) return OnDevice.describeImage(jpeg, language) ?: error("The model didn't return a description.")
        val b64 = kotlin.io.encoding.Base64.Default.encode(jpeg)
        val prompt = "$ALT_PROMPT Write it in ${Lang.name(language)}."
        val out = when (c.provider.api) {
            AiApi.OnDevice -> error("unreachable: on-device answers above")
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
    suspend fun models(c: AiConfig): List<String> {
        val get: suspend (String, Map<String, String>) -> JsonElement = { url, headers ->
            val r = request(Req(url).apply { headers.forEach { (k, v) -> header(k, v) } })
            if (!r.ok) throw HttpError(r.code, r.body, runCatching { json.parseToJsonElement(r.body)["error"].let { it["message"].str ?: it.str } }.getOrNull() ?: "HTTP ${r.code}")
            json.parseToJsonElement(r.body)
        }
        return when (c.provider.api) {
            AiApi.OnDevice -> listOf(AiProvider.OnDevice.defaultModel)
            AiApi.Anthropic -> get("${c.endpoint}/models?limit=100", mapOf("x-api-key" to c.apiKey, "anthropic-version" to "2026-10-21"))["data"].list.mapNotNull { it["id"].str }
            AiApi.Gemini -> get("${c.endpoint}/models?pageSize=200", mapOf("x-goog-api-key" to c.apiKey))["models"].list
                .filter { m -> m["supportedGenerationMethods"].list.any { it.str == "generateContent" } }
                .mapNotNull { it["name"].str?.removePrefix("models/") }
            AiApi.OpenAiCompatible -> get("${c.endpoint}/models", mapOf("Authorization" to "Bearer ${c.apiKey}"))["data"].list.mapNotNull { it["id"].str }.sorted()
        }
    }

}
