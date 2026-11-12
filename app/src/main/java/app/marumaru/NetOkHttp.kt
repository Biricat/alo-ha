package app.marumaru

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody

// OkHttp versions of the request helpers, for Android code that hasn't moved to shared code yet. Each file switches
// to the shared ones (Req, Body) as it moves; this file goes when the last one has.

fun call(b: Request.Builder, token: String?): JsonElement {
    // Callers that need their own (Wikipedia's policy) set it first; everyone else gets the default.
    if (b.build().header("User-Agent") == null) b.header("User-Agent", "$USER_AGENT (Android)")
    token?.let { b.header("Authorization", if (it.startsWith("Basic ")) it else "Bearer $it") }
    return http.newCall(b.build()).execute().use {
        val body = it.body.string()
        if (!it.isSuccessful) {
            val parsed = runCatching { json.parseToJsonElement(body) }.getOrNull()
            val msg = parsed["message"].str ?: parsed["error_description"].str ?: parsed["error"].let { e -> e["message"].str ?: e.str }
            throw HttpError(it.code, body, msg ?: "HTTP ${it.code}")
        }
        if (body.isBlank()) JsonNull else json.parseToJsonElement(body)
    }
}

fun send(url: String, method: String, body: RequestBody?, token: String?) = call(Request.Builder().url(url).method(method, body), token)

fun postMultipart(url: String, fields: List<Pair<String, String>>, file: RequestBody, fileName: String, token: String?, fileField: String = "file") = call(
    Request.Builder().url(url).post(
        MultipartBody.Builder().setType(MultipartBody.FORM)
            .apply { fields.forEach { (k, v) -> addFormDataPart(k, v) } }
            .addFormDataPart(fileField, fileName, file)
            .build(),
    ),
    token,
)

/** OkHttp interceptor for the image loader: adds your token for private-network hosts only (their media may need signing in). */
val privateImageAuth = okhttp3.Interceptor { chain ->
    val req = chain.request()
    val t = PrivateNet.tokens[req.url.host]
    chain.proceed(if (t != null && req.header("Authorization") == null && req.url.isHttps) req.newBuilder().header("Authorization", "Bearer $t").build() else req)
}
