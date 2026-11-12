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
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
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
import app.marumaru.Network
import app.marumaru.Post
import app.marumaru.Sources
import app.marumaru.friendly
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/** Popular posts from a few networks, read with the same clients the Android app uses. */
suspend fun popular(): Pair<List<Post>, List<String>> = coroutineScope {
    val networks = listOf(Network.Bluesky, Network.Mastodon, Network.Nostr)
    val pages = networks.map { n -> n to async { runCatching { Sources.public(n, null, null) } } }
        .map { (n, d) -> n to d.await() }
    // Labelled on the device, as the full app does: topics and tone from the text, what's pictured and nudity.
    val posts = app.marumaru.Classify.tag(pages.flatMap { (_, r) -> r.getOrNull()?.posts.orEmpty().take(15) }, images = true).sortedByDescending { it.createdAt }
    posts to pages.mapNotNull { (n, r) -> r.exceptionOrNull()?.let { "${n.label}: ${it.friendly}" } }
}

/** The app's first shared screen; the full MaruMaru screens replace it as they move into shared code. */
@Composable
fun MaruMaruApp() {
    app.marumaru.MaruMaruTheme(app.marumaru.ThemeMode.System) {
        var result by remember { mutableStateOf<Pair<List<Post>, List<String>>?>(null) }
        LaunchedEffect(Unit) { result = popular() }
        Scaffold { pad ->
            val r = result
            if (r == null) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
                item { Text("MaruMaru", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp)) }
                item { Text(r.first.groupingBy { it.network.label }.eachCount().entries.joinToString(" · ") { "${it.key} ${it.value}" }, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 16.dp)) }
                items(r.second) { Text(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 16.dp)) }
                items(r.first, key = { it.id }) { p ->
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        p.avatar?.let { coil3.compose.AsyncImage(it, null, Modifier.size(40.dp).clip(androidx.compose.foundation.shape.CircleShape)) }
                        Text("${p.author} · ${p.network.label}", style = MaterialTheme.typography.titleSmall)
                        Text(p.handle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(p.text, style = MaterialTheme.typography.bodyMedium, maxLines = 6)
                        val labels = (p.topics + listOfNotNull(p.emotion) + p.imageLabels + listOfNotNull("nudity".takeIf { p.nudity })).joinToString(" · ")
                        if (labels.isNotEmpty()) Text(labels, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
