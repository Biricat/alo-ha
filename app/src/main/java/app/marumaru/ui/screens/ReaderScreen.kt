package app.marumaru.ui.screens

import app.marumaru.model.TextFormat
import app.marumaru.model.TimeStyle
import app.marumaru.model.cleanHost
import app.marumaru.net.FeedItem
import app.marumaru.net.Web
import app.marumaru.net.WebFeed
import app.marumaru.net.friendly
import app.marumaru.net.get
import app.marumaru.net.html
import app.marumaru.net.list
import app.marumaru.text.inline
import app.marumaru.ui.state.FeedViewModel
import app.marumaru.ui.text.RichBlock
import app.marumaru.ui.theme.Ix
import app.marumaru.ui.theme.vec
import app.marumaru.ui.components.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.marumaru.ui.components.AppBar
import app.marumaru.ui.components.AppBarActions
import app.marumaru.ui.components.EmptyScreen
import app.marumaru.ui.components.EmptyScreenAction
import coil3.compose.AsyncImage
import kotlinx.coroutines.async

/**
 * Reads a linked article from its site's RSS/Atom feed: the matching entry in full (when the feed carries it),
 * then the site's other recent entries.
 */
@Composable
fun ReaderScreen(vm: FeedViewModel, url: String, feedUrl: String) {
    val browser = LocalUriHandler.current
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Result<WebFeed>?>(null) }
    var reading by remember { mutableStateOf<FeedItem?>(null) }
    var page by remember { mutableStateOf<FeedItem?>(null) }
    LaunchedEffect(feedUrl, attempt) {
        kotlinx.coroutines.coroutineScope {
            // The page itself is fetched alongside the feed, for when the feed doesn't carry the article in full.
            val article = async { runCatching { vm.webArticle(url) }.getOrNull() }
            val f = runCatching { vm.webFeed(feedUrl) }
            val entry = f.getOrNull()?.items?.firstOrNull { Web.samePage(it.link, url) }
            if ((entry?.html?.let { html(it).length } ?: 0) >= 600) {
                article.cancel()
                reading = entry
                result = f
                return@coroutineScope
            }
            // Not in the feed, or only a summary there: the page, shown once, so the text isn't swapped while you read.
            val a = article.await()
            page = a
            reading = a?.let { entry?.copy(html = it.html, image = entry.image ?: it.image) ?: it } ?: entry
            result = if (f.isFailure && a != null) Result.success(WebFeed("", cleanHost(url), emptyList())) else f
        }
    }
    val feed = result?.getOrNull()
    Scaffold(
        topBar = {
            AppBar(
                title = feed?.title?.ifBlank { null } ?: cleanHost(url),
                subtitle = cleanHost(url),
                // Back from another entry returns to the article you opened; from that article, leaves.
                navigateUp = { val r = reading; if (r != null && !Web.samePage(r.link, url) && r.link != page?.link) reading = page ?: feed?.items?.firstOrNull { Web.samePage(it.link, url) } else vm.pop() },
                actions = {
                    AppBarActions(listOf(app.marumaru.ui.components.AppBar.Action("Open in browser", Ix.Open.vec(), onClick = { runCatching { browser.openUri(reading?.link ?: url) } })))
                },
            )
        },
    ) { pad ->
        val r = result
        when {
            r == null -> Box(Modifier.padding(pad)) { Loading() }
            r.isFailure -> Box(Modifier.padding(pad)) {
                EmptyScreen("Couldn't read the site's feed: ${r.exceptionOrNull()?.friendly}", actions = listOf(EmptyScreenAction("Open in browser", Ix.Open.vec()) { runCatching { browser.openUri(url) } }))
            }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
                val item = reading
                if (item != null) {
                    item(key = "article") {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(item.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                            item.at?.let { Text(timeLabel(it, TimeStyle.Absolute), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            item.image?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))) }
                            RichBlock(item.html, TextFormat.Html, style = MaterialTheme.typography.bodyLarge)
                            OutlinedButton(onClick = { runCatching { browser.openUri(item.link) } }, modifier = Modifier.fillMaxWidth()) { Text("Read on ${cleanHost(item.link)}") }
                        }
                        HorizontalDivider(thickness = 0.5.dp)
                    }
                } else if (feed!!.items.none { Web.samePage(it.link, url) } && feed.items.isNotEmpty()) {
                    item { Text("This article isn't in the site's feed any more. Here's what's recent.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(16.dp)) }
                }
                if (feed!!.items.any { it.link != reading?.link }) item { Text("More from ${feed.title.ifBlank { cleanHost(url) }}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp)) }
                items(feed!!.items.filter { it != item }, key = { it.link + it.title }) { e ->
                    Row(
                        Modifier.fillMaxWidth().clickable(onClickLabel = "Read") { reading = e }.padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(e.title, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            e.at?.let { Text(timeLabel(it, TimeStyle.Relative), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        e.image?.let { AsyncImage(it, null, contentScale = ContentScale.Crop, modifier = Modifier.size(64.dp).clip(RoundedCornerShape(8.dp))) }
                    }
                }
            }
        }
    }
}

/** A Wikipedia article read in the app. */
@Composable
fun WikiScreen(vm: FeedViewModel, host: String, title: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember { mutableStateOf<Result<Web.WikiArticle>?>(null) }
    LaunchedEffect(host, title, attempt) { result = runCatching { vm.wiki(host, title) } }
    val a = result?.getOrNull()
    Scaffold(
        topBar = {
            AppBar(
                title = a?.title ?: title.replace('_', ' '), subtitle = "Wikipedia · " + host.substringBefore('.'),
                navigateUp = { vm.pop() },
                actions = { AppBarActions(listOf(app.marumaru.ui.components.AppBar.Action("Open in browser", Ix.Open.vec(), onClick = { openExternally(ctx, a?.url ?: "https://$host/wiki/$title") }))) },
            )
        },
    ) { pad ->
        val r = result
        when {
            r == null -> Box(Modifier.padding(pad)) { Loading() }
            r.isFailure -> Box(Modifier.padding(pad)) { EmptyScreen(r.exceptionOrNull()?.friendly ?: "Couldn't load the article.", actions = listOf(EmptyScreenAction("Retry", Ix.Refresh.vec()) { attempt++ })) }
            else -> LazyColumn(Modifier.fillMaxSize(), contentPadding = pad) {
                item {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(a!!.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        if (a.description.isNotBlank()) Text(a.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        a.image?.let { AsyncImage(it, null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))) }
                        wikiBlocks(a.html).forEach { b ->
                            when (b.kind) {
                                "h2" -> Text(html(b.html), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp))
                                "h3" -> Text(html(b.html), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                                "h4" -> Text(html(b.html), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 6.dp))
                                "li" -> androidx.compose.foundation.layout.Row(Modifier.padding(start = 4.dp)) {
                                    Text("•", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(end = 10.dp))
                                    RichBlock(b.html, TextFormat.Html, style = MaterialTheme.typography.bodyLarge)
                                }
                                else -> RichBlock(b.html, TextFormat.Html, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp))
                            }
                        }
                        Text("From Wikipedia, under CC BY-SA 4.0.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { openExternally(ctx, a.url) }, modifier = Modifier.fillMaxWidth()) { Text("Open on Wikipedia") }
                    }
                }
            }
        }
    }
}

/** A YouTube video played in the app through YouTube's privacy-enhanced embed. */
@android.annotation.SuppressLint("SetJavaScriptEnabled")
@Composable
fun YoutubeScreen(vm: FeedViewModel, id: String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // Straight to Android (the YouTube app or a browser); the app's own link handler would bring it back here.
    val openExternally = {
        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/watch?v=$id"))) }
    }
    LaunchedEffect(id) { vm.youtubeInfo(id) }
    val info = vm.youtube[id]
    Scaffold(
        topBar = {
            AppBar(
                title = info?.title ?: "YouTube", subtitle = info?.channel ?: "YouTube", navigateUp = { vm.pop() },
                actions = { AppBarActions(listOf(app.marumaru.ui.components.AppBar.Action("Open in YouTube", Ix.Open.vec(), onClick = { openExternally() }))) },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            YoutubePlayer(id, Modifier.fillMaxWidth().aspectRatio(16f / 9f))
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                info?.title?.let { Text(it, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold) }
                info?.channel?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                OutlinedButton(onClick = { openExternally() }, modifier = Modifier.fillMaxWidth()) { Text("Open in YouTube") }
            }
        }
    }
}

/** Hands a link straight to Android (an app or the browser), bypassing Hiroba's own link handling. */
fun openExternally(ctx: android.content.Context, url: String) {
    runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
}

/** YouTube's own player for [id], playing at once. Used inline in posts and on the YouTube screen. */
@Composable
fun YoutubePlayer(id: String, modifier: Modifier) = androidx.compose.ui.viewinterop.AndroidView(
    factory = { ctx ->
        android.webkit.WebView(ctx).apply {
            settings.javaScriptEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false
            settings.domStorageEnabled = true
            webChromeClient = android.webkit.WebChromeClient()
            setBackgroundColor(android.graphics.Color.BLACK)
            // YouTube refuses embeds without a referrer (error 153), so the player is asked for with one.
            loadUrl("https://www.youtube.com/embed/$id?autoplay=1&playsinline=1&rel=0", mapOf("Referer" to "https://marumaru.app/"))
        }
    },
    onRelease = { it.destroy() },
    modifier = modifier,
)

/** One block of a Wikipedia extract: a heading (h2–h4), a paragraph (p) or a list item (li), with its inner HTML. */
internal data class WikiBlock(val kind: String, val html: String)

/** Splits an extract into blocks; sections left empty (See also, References…) and empty paragraphs drop out. */
internal fun wikiBlocks(html: String): List<WikiBlock> {
    val blocks = Regex("""<(h2|h3|h4|p|li)\b[^>]*>(.*?)</\1>""", RegexOption.DOT_MATCHES_ALL).findAll(html)
        .map { WikiBlock(it.groupValues[1], it.groupValues[2].trim()) }
        .filter { it.html.replace(Regex("<[^>]+>"), "").isNotBlank() }.toList()
    // A heading with nothing under it before the next heading of the same or higher rank goes too.
    return blocks.filterIndexed { i, b ->
        !b.kind.startsWith("h") || blocks.drop(i + 1).firstOrNull()?.let { !it.kind.startsWith("h") || it.kind > b.kind } == true
    }
}
