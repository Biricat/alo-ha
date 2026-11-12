package app.marumaru.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A post as the first shared screen shows it. Replaced by the app's own Post model as it moves here. */
data class SharedPost(val author: String, val handle: String, val text: String)

private val http by lazy { HttpClient() }
private val json = Json { ignoreUnknownKeys = true }

/** Bluesky's public What's Hot feed: proves networking and parsing run the same on Android and iOS. */
suspend fun hotOnBluesky(): List<SharedPost> {
    val body = http.get("https://public.api.bsky.app/xrpc/app.bsky.feed.getFeed?feed=at://did:plc:z72i7hdynmk6r22z27h6tvur/app.bsky.feed.generator/whats-hot&limit=30").bodyAsText()
    return json.parseToJsonElement(body).jsonObject["feed"]!!.jsonArray.map { item ->
        val post = item.jsonObject["post"]!!.jsonObject
        val author = post["author"]!!.jsonObject
        SharedPost(
            author["displayName"]?.jsonPrimitive?.content?.ifBlank { null } ?: author["handle"]!!.jsonPrimitive.content,
            "@" + author["handle"]!!.jsonPrimitive.content,
            (post["record"] as? JsonObject)?.get("text")?.jsonPrimitive?.content.orEmpty(),
        )
    }
}

/** The app's first shared screen; the full MaruMaru screens replace it as they move into shared code. */
@Composable
fun MaruMaruApp() {
    MaterialTheme(colorScheme = darkColorScheme()) {
        var posts by remember { mutableStateOf<Result<List<SharedPost>>?>(null) }
        LaunchedEffect(Unit) { posts = runCatching { hotOnBluesky() } }
        Scaffold { pad ->
            val r = posts
            when {
                r == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                r.isFailure -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) { Text("Couldn't load: ${r.exceptionOrNull()?.message}") }
                else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
                    item { Text("MaruMaru", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp)) }
                    items(r.getOrThrow()) { p ->
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(p.author, style = MaterialTheme.typography.titleSmall)
                            Text(p.handle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(p.text, style = MaterialTheme.typography.bodyMedium)
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
