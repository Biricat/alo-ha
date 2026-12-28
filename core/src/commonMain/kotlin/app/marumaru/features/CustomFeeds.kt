package app.marumaru.features

import app.marumaru.model.publicNetworks
import app.marumaru.config.Brand
import kotlinx.coroutines.IO
import app.marumaru.platform.ConcurrentHashMap
import app.marumaru.model.Account
import app.marumaru.model.FeedSource
import app.marumaru.model.Network
import app.marumaru.model.Person
import app.marumaru.model.Post
import app.marumaru.model.Sort
import app.marumaru.model.cleanHost
import app.marumaru.model.domainBlocked
import app.marumaru.model.filtered
import app.marumaru.model.personKey
import app.marumaru.model.threadsDomains
import app.marumaru.net.HttpError
import app.marumaru.net.Job
import app.marumaru.net.Page
import app.marumaru.net.Paged
import app.marumaru.net.Pixelfed
import app.marumaru.net.enc
import app.marumaru.net.get
import app.marumaru.net.hostRetryDelay
import app.marumaru.net.job
import app.marumaru.net.json
import app.marumaru.net.list
import app.marumaru.net.normalizedServer
import app.marumaru.net.post
import app.marumaru.net.query
import app.marumaru.net.str
import app.marumaru.networks.hubzilla.Hubzilla
import app.marumaru.networks.loops.Loops
import app.marumaru.networks.peertube.peertubePost
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * One thing a custom feed shows, and where to take it from: only [networks] (none = all), only [servers] (hashtags
 * and keywords are looked up there; none = everywhere), and with [mediaOnly], only posts with pictures or video.
 */
@Serializable
data class CustomSource(
    val kind: Kind,
    val value: String,
    val networks: Set<Network> = emptySet(),
    val servers: List<String> = emptyList(),
    val mediaOnly: Boolean = false,
) {
    enum class Kind(val label: String, val hint: String) {
        Person("Person", "@user@server, a Bluesky handle, or an npub"),
        Tag("Hashtag", "#photography"),
        Server("Server", "mastodon.art"),
        Keyword("Keyword", "solar eclipse"),
        Community("Community", "technology@lemmy.world"),
    }

    companion object {
        /**
         * What [text] could be, most likely first: "#cats" is a hashtag, "@a@b" a person, "c/x" or "x@lemmy.host" a
         * community, "host.tld" a server or a Bluesky handle, plain words a hashtag or a keyword.
         */
        fun readings(text: String): List<CustomSource> {
            val v = text.trim()
            if (v.isEmpty()) return emptyList()
            val word = v.removePrefix("#").filter { it.isLetterOrDigit() || it == '_' }
            // Several at once, comma-separated: one entry that brings posts with any of them.
            val parts = v.split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.size > 1) {
                val tags = parts.map { p -> p.removePrefix("#").filter { it.isLetterOrDigit() || it == '_' } }.filter { it.isNotEmpty() }.distinct()
                return listOfNotNull(
                    CustomSource(Kind.Keyword, parts.map { it.removePrefix("#") }.distinct().joinToString(", ")).takeIf { parts.none { it.startsWith("#") } },
                    tags.takeIf { it.size > 1 }?.let { CustomSource(Kind.Tag, it.joinToString(", ")) },
                )
            }
            return when {
                v.startsWith("#") -> listOf(CustomSource(Kind.Tag, word))
                v.startsWith("c/") || v.startsWith("!") -> listOf(CustomSource(Kind.Community, v.removePrefix("c/").removePrefix("!")))
                v.startsWith("@") || v.startsWith("npub") -> listOf(CustomSource(Kind.Person, v))
                v.startsWith("http") -> listOf(CustomSource(Kind.Server, cleanHost(v)))
                ' ' !in v && '@' in v -> listOf(CustomSource(Kind.Person, v), CustomSource(Kind.Community, v))
                ' ' !in v && '.' in v -> listOf(CustomSource(Kind.Server, cleanHost(v)), CustomSource(Kind.Person, v))
                else -> listOfNotNull(word.takeIf { it.isNotEmpty() }?.let { CustomSource(Kind.Tag, it) }, CustomSource(Kind.Keyword, v))
            }
        }
    }

    /** A keyword or hashtag entry can hold several, comma-separated; posts with any of them come through. */
    val words get() = value.split(',').map { it.trim().removePrefix("#") }.filter { it.isNotEmpty() }

    val title get() = when (kind) {
        Kind.Tag -> words.joinToString(" or ") { "#$it" }
        Kind.Person -> "@" + value.removePrefix("@")
        Kind.Community -> "c/" + value.removePrefix("c/").removePrefix("!")
        Kind.Keyword -> words.joinToString(" or ") { "\u201c$it\u201d" }
        Kind.Server -> value
    }

    /** "Everywhere", or the networks and servers it's limited to. */
    val where get() = listOfNotNull(
        networks.takeIf { it.isNotEmpty() }?.joinToString { it.label },
        servers.takeIf { it.isNotEmpty() }?.joinToString(),
        "pictures and video only".takeIf { mediaOnly },
    ).joinToString(" · ").ifEmpty { if (kind == Kind.Tag || kind == Kind.Keyword) "Everywhere" else "" }

    /** Whether [p], brought in by this, is within its limits. */
    fun keeps(p: Post) = (networks.isEmpty() || p.network in networks) && (!mediaOnly || p.media.isNotEmpty())

    /** Same thing, whatever its limits: one row per thing in a feed. */
    val key get() = "$kind:${value.lowercase()}"
}

/**
 * One step of a custom feed. Steps run top to bottom: [Type.Bring] adds posts from a source; [Type.Leave] drops the
 * posts above it that match; [Type.Keep] drops the ones that don't; [Type.Sort] sets the order. A source only goes
 * through the steps below it, so a later Bring can add back something an earlier Leave out dropped.
 */
@Serializable
data class FeedStep(
    val type: Type,
    val source: CustomSource? = null,
    val field: Field = Field.Words,
    val values: List<String> = emptyList(),
    val order: Order = Order.Newest,
) {
    enum class Type(val label: String) { Bring("Bring in"), Leave("Leave out"), Keep("Keep only"), Sort("Order") }

    enum class Field(val label: String, val hint: String) {
        Words("Words", "a word or phrase"),
        Tags("Hashtags", "#hashtag"),
        People("People", "@name@server or a Bluesky handle"),
        Servers("Servers", "server.social"),
        Links("Link sites", "news-site.com"),
        Networks("Networks", ""),
        Languages("Languages", ""),
        Kinds("Kinds of post", ""),
    }

    enum class Order(val label: String) { Newest("Newest first"), Active("Most liked first") }

    companion object {
        /** Values a [Field.Kinds] step picks from. */
        val kinds = listOf("replies" to "Replies", "reposts" to "Reposts and boosts", "text" to "Without pictures or video", "media" to "With pictures or video", "sensitive" to "Marked sensitive")
        private val href = Regex("""href="https?://([^/"]+)""")
    }

    /** Where [p] links to: its link card and the links in its text. */
    private fun linkHosts(p: Post) = (listOfNotNull(p.card?.url?.let(::cleanHost)) + href.findAll(p.body).map { it.groupValues[1].lowercase().removePrefix("www.") }).toSet()

    fun matches(p: Post): Boolean = when (field) {
        Field.Words -> values.any { w -> p.text.contains(w, true) || p.title?.contains(w, true) == true }
        Field.Tags -> values.any { t -> Regex("(?i)(?<![\\w])#${Regex.escape(t.removePrefix("#"))}(?![\\w])").containsMatchIn(p.text) }
        Field.People -> values.any { personKey(p.network, it) == personKey(p.network, p.handle) || p.handle.removePrefix("@").equals(it.removePrefix("@"), ignoreCase = true) }
        Field.Servers -> domainBlocked(p.authorDomain, values.toSet())
        Field.Links -> linkHosts(p).any { domainBlocked(it, values.toSet()) }
        Field.Networks -> p.network.name in values
        Field.Languages -> p.lang?.substringBefore('-') in values
        Field.Kinds -> values.any { k ->
            when (k) { "replies" -> p.isReply; "reposts" -> p.repostBy != null; "text" -> p.media.isEmpty(); "media" -> p.media.isNotEmpty(); "sensitive" -> p.sensitive; else -> false }
        }
    }

    /** Whether [p] gets past this step. A post whose language isn't known passes a language step. */
    fun passes(p: Post) = when (type) {
        Type.Leave -> values.isEmpty() || !matches(p)
        Type.Keep -> values.isEmpty() || matches(p) || (field == Field.Languages && p.lang == null)
        else -> true
    }

    /** What it does, in a few words, for the step's header. */
    val summary get() = when (type) {
        Type.Bring -> source?.let { s -> s.title + s.where.takeIf { it.isNotEmpty() && it != "Everywhere" }?.let { " · $it" }.orEmpty() } ?: ""
        Type.Sort -> order.label
        else -> field.label + if (values.isEmpty()) "" else ": " + values.joinToString(", ") { v ->
            when (field) {
                Field.Networks -> runCatching { Network.valueOf(v).label }.getOrDefault(v)
                Field.Languages -> Lang.name(v)
                Field.Kinds -> kinds.firstOrNull { it.first == v }?.second ?: v
                Field.Tags -> "#$v"
                else -> v
            }
        }
    }
}

/** A feed you build from [steps]. Feeds saved before steps existed are turned into steps by [migrated]. */
@Serializable
data class CustomFeed(
    val id: String,
    val name: String,
    val steps: List<FeedStep> = emptyList(),
    // From earlier versions; [migrated] turns them into steps.
    @kotlinx.serialization.SerialName("sources") val oldSources: List<CustomSource> = emptyList(),
    val hideNetworks: Set<Network> = emptySet(),
    val skipServers: List<String> = emptyList(),
    val hidePeople: List<String> = emptyList(),
    val hideTags: List<String> = emptyList(),
    val muted: List<String> = emptyList(),
    val replies: Boolean = true,
    val reposts: Boolean = true,
    val textPosts: Boolean = true,
    val languages: Set<String> = emptySet(),
    val networks: Set<Network> = emptySet(),
    val servers: List<String> = emptyList(),
    val mediaOnly: Boolean = false,
) {
    /** Everything it brings in, in step order. */
    val sources get() = steps.mapNotNull { it.source.takeIf { _ -> it.type == FeedStep.Type.Bring } }

    /** The filters [s]'s posts go through: every Leave out and Keep only step below where it's brought in. */
    fun filtersFor(s: CustomSource): List<FeedStep> {
        val at = steps.indexOfFirst { it.type == FeedStep.Type.Bring && it.source?.key == s.key }
        return steps.drop(at + 1).filter { it.type == FeedStep.Type.Leave || it.type == FeedStep.Type.Keep }
    }

    /** Whether [p], brought in by [s], makes it into the feed. */
    fun keeps(s: CustomSource, p: Post) = s.keeps(p) && filtersFor(s).all { it.passes(p) }

    /** Adds [value] to a Leave out step for [field] at the bottom, starting one if the last step isn't. */
    fun leaveOut(field: FeedStep.Field, value: String): CustomFeed {
        val last = steps.lastOrNull()
        return if (last?.type == FeedStep.Type.Leave && last.field == field) copy(steps = steps.dropLast(1) + last.copy(values = (last.values + value).distinct()))
            else copy(steps = steps + FeedStep(FeedStep.Type.Leave, field = field, values = listOf(value)))
    }

    /** The order the last Order step asks for. */
    val order get() = steps.lastOrNull { it.type == FeedStep.Type.Sort }?.order ?: FeedStep.Order.Newest

    /** An earlier version's feed as steps: what it showed, then what it hid. */
    fun migrated(): CustomFeed {
        if (steps.isNotEmpty() || oldSources.isEmpty()) return this
        fun leave(f: FeedStep.Field, v: List<String>) = v.takeIf { it.isNotEmpty() }?.let { FeedStep(FeedStep.Type.Leave, field = f, values = it) }
        val kinds = listOfNotNull("replies".takeIf { !replies }, "reposts".takeIf { !reposts }, "text".takeIf { !textPosts })
        val steps = oldSources.map { s ->
            FeedStep(FeedStep.Type.Bring, s.copy(networks = s.networks + networks, servers = (s.servers + servers).distinct(), mediaOnly = s.mediaOnly || mediaOnly))
        } + listOfNotNull(
            leave(FeedStep.Field.Networks, hideNetworks.map { it.name }),
            leave(FeedStep.Field.Servers, skipServers),
            leave(FeedStep.Field.People, hidePeople),
            leave(FeedStep.Field.Tags, hideTags),
            leave(FeedStep.Field.Words, muted),
            leave(FeedStep.Field.Kinds, kinds),
            languages.takeIf { it.isNotEmpty() }?.let { FeedStep(FeedStep.Type.Keep, field = FeedStep.Field.Languages, values = it.toList()) },
        )
        return CustomFeed(id, name, steps)
    }

    /** How it rides along as a Home tab. */
    fun asSource() = FeedSource(CUSTOM, Network.Mastodon, "custom", id, name, "${sources.size} sources")

    companion object { const val CUSTOM = "custom" }
}

/** Loads custom feed sources from whichever networks they live on. Suspend/blocking; run on Dispatchers.IO. */
object CustomFeeds {

    /** No search was sent. This source cannot be used, even when the server is healthy. */
    class UnavailableSource(message: String) : IllegalStateException(message)

    /** What software a server runs, from its NodeInfo. */
    fun software(host: String): Network = software(host, sameServer = false)

    private fun software(host: String, sameServer: Boolean): Network {
        val links = get("https://$host/.well-known/nodeinfo")["links"].list
        // Servers can list other links too (PeerTube adds its ActivityPub actor); take the newest NodeInfo schema.
        val href = links.filter { it["rel"].str.orEmpty().contains("nodeinfo.diaspora.software/ns/schema") }.maxByOrNull { it["rel"].str.orEmpty() }?.get("href").str
        if (href == null) error("$host doesn't say what it runs.")
        if (sameServer && !sameServerLink(host, href)) error("$host lists its software on a different server.")
        val info = get(href)
        val name = info["software"]["name"].str.orEmpty().lowercase()
        return when {
            name in setOf("misskey", "sharkey", "firefish", "iceshrimp", "cherrypick", "foundkey", "calckey") -> Network.Misskey
            name == "lemmy" -> Network.Lemmy
            name == "peertube" -> Network.PeerTube
            name == "loops" -> Network.Loops
            name == "pixelfed" -> Network.Pixelfed
            name == "friendica" -> Network.Friendica
            name == "hubzilla" -> Network.Hubzilla
            name in setOf("mastodon", "gotosocial", "akkoma", "pleroma", "hometown", "glitch-soc", "snac") -> Network.Mastodon
            else -> throw UnavailableSource("$host runs ${name.ifBlank { "something" }} ${Brand.NAME} can't read yet.")
        }
    }

    /** "@user@server" on any software, a Bluesky handle, or a Nostr npub/key: who it is. Blocking. */
    fun resolvePerson(value: String, accounts: List<Account>): ProfileRef {
        val v = value.trim().removePrefix("@")
        return when {
            v.startsWith("npub") || (v.length == 64 && v.all { it.isLetterOrDigit() }) -> Links.profile(Network.Nostr, "relays", v, accounts)
            '@' !in v && '.' in v -> Links.profile(Network.Bluesky, "bsky.app", v, accounts) // a Bluesky handle is a domain
            '@' !in v -> error("Who's \"$v\"? Write @name@server, or a Bluesky handle like name.bsky.social.")
            else -> {
                val host = v.substringAfter('@')
                Links.profile(if (host in threadsDomains) null else runCatching { software(host) }.getOrNull(), host, v, accounts)
            }
        }
    }

    internal fun sameServerLink(host: String, href: String): Boolean {
        if (!href.startsWith("https://", true)) return false
        val authority = href.drop(8).substringBefore('/').substringBefore('?').substringBefore('#')
        return normalizedServer(authority).let { it.isNotEmpty() && it == normalizedServer(host) }
    }

    /** An explicit server gets its own results, failure and cursor. Only unrestricted searches split by network. */
    fun jobs(feed: CustomFeed, accounts: List<Account>, renewed: Renewed): List<Job> = feed.sources.flatMap { s -> perNetwork(s).map { s to it } }.flatMapIndexed { index, (s, part) ->
        if (s.servers.isNotEmpty() && (s.kind == CustomSource.Kind.Tag || s.kind == CustomSource.Kind.Keyword)) {
            return@flatMapIndexed serverJobs(s, accounts, { software(it, sameServer = true) }) { n, host, readers, cursor ->
                serverPage(feed, s, n, host, readers, renewed, cursor)
            }
        }
        val label = if (part !== s) "${part.networks.first().label} · ${s.title}" else s.title + s.where.takeIf { it.isNotEmpty() && it != "Everywhere" }?.let { " ($it)" }.orEmpty()
        listOf(job(label, key = "custom:$index:$label") { cursor ->
            load(part, accounts, renewed, cursor).let { p -> p.copy(posts = p.posts.filter { feed.keeps(s, it) }) }
        })
    }

    internal fun serverJobs(
        source: CustomSource, accounts: List<Account>,
        detect: (String) -> Network, read: suspend (Network, String, List<Account>, String?) -> Page,
    ): List<Job> {
        val byHost = accounts.filter {
            it.network in publicNetworks && (source.networks.isEmpty() || it.network in source.networks)
        }.groupBy { it.host }
        val hosts = source.servers.map { cleanHost(it.lowercase()) }.groupBy(::normalizedServer)
        return hosts.mapNotNull { (authority, aliases) ->
            if (authority.isEmpty()) return@mapNotNull null
            // Prefer an explicitly named sign-in, but never give its token to a different spelling.
            val discoveryHost = aliases.firstOrNull { it in byHost } ?: aliases.first()
            // A freshly edited feed must not share the old one's in-flight response, even for the same host.
            val key = "custom-server:${kotlin.uuid.Uuid.random()}"
            // Building a tab's jobs runs on Main. Resolve on the first read and keep it for that job's later pages.
            val software by lazy { detect(discoveryHost) }
            job("${source.title} · $authority", authority, source.kind.name, key) { cursor ->
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val n = software
                    if (n !in publicNetworks || source.networks.isNotEmpty() && n !in source.networks) {
                        throw UnavailableSource("$authority runs ${n.label}, outside this feed's networks.")
                    }
                    val host = aliases.firstOrNull { name -> byHost[name]?.any { it.network == n } == true } ?: discoveryHost
                    val signedIn = byHost[host].orEmpty().filter { it.network == n }
                    // Only use backends that send the query to this exact server.
                    when (n) {
                        Network.Mastodon, Network.Pixelfed, Network.Misskey, Network.PeerTube -> Unit
                        Network.Friendica -> if (source.kind == CustomSource.Kind.Tag && signedIn.isEmpty()) throw UnavailableSource("Sign in to see tags on $authority.")
                        Network.Loops -> if (source.kind == CustomSource.Kind.Keyword && signedIn.isEmpty()) throw UnavailableSource("Sign in to search $authority.")
                        Network.Lemmy -> if (source.kind == CustomSource.Kind.Tag) throw UnavailableSource("$authority doesn't support hashtag searches.")
                        else -> throw UnavailableSource("${Brand.NAME} can't search this server for ${source.title}.")
                    }
                    read(n, host, signedIn, cursor)
                }
            }
        }.ifEmpty {
            listOf(job(source.title, key = "custom-server:${kotlin.uuid.Uuid.random()}") { error("Enter a valid server address.") })
        }
    }

    /** [s] split by network where it's looked up on several. */
    fun perNetwork(s: CustomSource): List<CustomSource> = when {
        s.servers.isNotEmpty() || (s.kind != CustomSource.Kind.Tag && s.kind != CustomSource.Kind.Keyword) -> listOf(s)
        else -> publicNetworks.filter { s.networks.isEmpty() || it in s.networks }.map { s.copy(networks = setOf(it)) }
    }

    /** The first page of [s] as [feed] would show it: for the editor, to say at once whether a source works. */
    suspend fun preview(feed: CustomFeed, s: CustomSource, accounts: List<Account>, renewed: Renewed): List<Post> =
        load(s, accounts, renewed, null).posts.filter { feed.keeps(s, it) }

    /**
     * The networks whose every server [s] should be asked, beyond the first page's one per network: hashtags and
     * keywords looked up everywhere (not limited to chosen servers), on the networks [feed] doesn't leave out.
     */
    fun everyServerOf(feed: CustomFeed, s: CustomSource): List<Network> {
        if (s.servers.isNotEmpty()) return emptyList()
        val nets = when (s.kind) {
            // Friendica tags require sign-in on that server. Links.tag already asks the account's own host.
            CustomSource.Kind.Tag -> listOf(Network.Mastodon, Network.Pixelfed, Network.Misskey)
            CustomSource.Kind.Keyword -> listOf(Network.Mastodon, Network.Pixelfed, Network.Friendica, Network.Misskey, Network.Lemmy, Network.PeerTube)
            else -> emptyList()
        }
        // Networks a step below drops (or doesn't keep) aren't asked at all.
        val nets2 = feed.filtersFor(s).filter { it.field == FeedStep.Field.Networks && it.values.isNotEmpty() }
        return nets.filter { n -> n in publicNetworks && (s.networks.isEmpty() || n in s.networks) && nets2.all { f -> (n.name in f.values) == (f.type == FeedStep.Type.Keep) } }
    }

    /** One page of [s] from one server, [host] running [n], already filtered as [feed] shows it. */
    suspend fun serverPage(feed: CustomFeed, s: CustomSource, n: Network, host: String, accounts: List<Account>, renewed: Renewed, cursor: String?): Page =
        eachWord(s, cursor) { w, c ->
            when {
                s.kind != CustomSource.Kind.Tag -> keyword("${n.name}|$host", w.value, accounts, renewed, c)
                n == Network.PeerTube -> {
                    // Links.tagPage uses a global index. An explicit host must answer for itself.
                    val start = c?.toIntOrNull() ?: 0
                    val q = query("tagsOneOf" to w.value, "count" to "30", "sort" to "-publishedAt", "start" to start.toString())
                    val videos = get("https://$host/api/v1/search/videos?$q")["data"].list
                    Page(videos.map { peertubePost(host, it, null) }, (start + videos.size).toString().takeIf { videos.isNotEmpty() })
                }
                else -> Links.tagPage("${n.name}|$host", w.value, accounts, renewed, c)
            }
        }.let { p -> p.copy(posts = p.posts.filter { feed.keeps(s, it) }) }

    /**
     * Several words or tags in one entry: each is looked up on its own and the pages merge; the cursor carries each
     * word's own cursor (packed, since those hold line breaks and tabs themselves).
     */
    suspend fun eachWord(s: CustomSource, cursor: String?, load: suspend (CustomSource, String?) -> Page): Page {
        val words = s.words
        if (words.size <= 1) return load(s.copy(value = words.firstOrNull() ?: s.value), cursor)
        // An empty packed position retries a word that was limited on its very first page.
        val todo = if (cursor == null) words.map { it to null } else cursor.lines().mapNotNull { line ->
            line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to unpack(it[1]).ifEmpty { null } }
        }
        return kotlinx.coroutines.coroutineScope {
            val pages = todo.map { (word, position) ->
                async(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { load(s.copy(value = word), position) }
                        .onFailure { if (it is CancellationException) throw it }
                }
            }.awaitAll()
            // A sibling's successful page cannot lift this server's longest Retry-After.
            fun limit(error: Throwable) = maxOf(hostRetryDelay(error), if ((error as? HttpError)?.code == 429) 60_000L else 0L)
            val limited = pages.mapNotNull { it.exceptionOrNull() }.maxByOrNull(::limit)
            val got = pages.mapNotNull { it.getOrNull() }
            if (got.isEmpty() && limited != null) throw limited
            val next = pages.mapIndexedNotNull { index, result ->
                val (word, position) = todo[index]
                val token = result.fold({ it.next }, { if (limit(it) > 0) position.orEmpty() else position })
                token?.let { "$word\t${pack(it)}" }
            }
            Page(
                got.flatMap { it.posts }.distinctBy { it.id }.sortedByDescending { it.createdAt },
                next.joinToString("\n").ifEmpty { null },
                retryAfterMs = maxOf(limited?.let(::limit) ?: 0L, got.maxOfOrNull { it.retryAfterMs } ?: 0L),
            )
        }
    }

    fun pack(c: String) = c.replace('\n', '\u0002').replace('\t', '\u0003')
    fun unpack(c: String) = c.replace('\u0002', '\n').replace('\u0003', '\t')

    /** With one network picked, network-wide lookups ask only that one. */
    private fun only(s: CustomSource) = s.networks.singleOrNull()

    /** Each of [s]'s servers with its software, as the "Network|host" keys [Links.tagPage] takes. */
    private fun serverKeys(s: CustomSource): List<String> = s.servers.mapNotNull { h ->
        runCatching { software(cleanHost(h)) }.getOrNull()?.takeIf { s.networks.isEmpty() || it in s.networks }?.let { "${it.name}|${cleanHost(h)}" }
    }

    /** The first page from every key at once, with each one's cursor for the next. */
    private suspend fun firstPages(keys: List<String>, load: suspend (key: String) -> Page): Page = kotlinx.coroutines.coroutineScope {
        val pages = keys.map { k -> async(kotlinx.coroutines.Dispatchers.IO) { k to runCatching { load(k) } } }.let { kotlinx.coroutines.awaitAll(*it.toTypedArray()) }
        if (pages.isNotEmpty() && pages.all { it.second.isFailure }) throw pages.first().second.exceptionOrNull()!!
        Page(pages.flatMap { it.second.getOrNull()?.posts.orEmpty() }.sortedByDescending { it.createdAt },
            joinCursors(pages.mapNotNull { (k, r) -> r.getOrNull()?.next?.let { k to it } }.toMap()))
    }

    private fun joinCursors(m: Map<String, String>) = m.entries.joinToString("\n") { "${it.key}\t${it.value}" }.ifEmpty { null }

    /** The next page from every source in [cursor] at once; sources that run out drop out. */
    private suspend fun morePages(cursor: String, load: suspend (key: String, cursor: String) -> Page): Page = kotlinx.coroutines.coroutineScope {
        val pages = cursor.lines().mapNotNull { l -> l.split('\t', limit = 2).takeIf { it.size == 2 } }.map { (key, c) ->
            async(kotlinx.coroutines.Dispatchers.IO) { key to runCatching { load(key, c) }.getOrNull()?.takeIf { it.next != c } }
        }.let { kotlinx.coroutines.awaitAll(*it.toTypedArray()) }
        Page(pages.flatMap { it.second?.posts.orEmpty() }.sortedByDescending { it.createdAt }, joinCursors(pages.mapNotNull { (k, p) -> p?.next?.let { k to it } }.toMap()))
    }

    /** A keyword page from [key]: "Network" for its usual search, "Network|host" for that server's. */
    private suspend fun keyword(key: String, q: String, accounts: List<Account>, renewed: Renewed, cursor: String?): Page {
        val n = Network.valueOf(key.substringBefore('|'))
        return Social.searchPosts(n, accounts.firstOrNull { it.network == n }, q, renewed, cursor, key.substringAfter('|', "").ifEmpty { null })
    }

    private suspend fun load(s: CustomSource, accounts: List<Account>, renewed: Renewed, cursor: String?): Page =
        if ((s.kind == CustomSource.Kind.Tag || s.kind == CustomSource.Kind.Keyword) && s.words.size > 1) eachWord(s, cursor) { w, c -> loadOne(w, accounts, renewed, c) }
        else loadOne(s, accounts, renewed, cursor)

    private suspend fun loadOne(s: CustomSource, accounts: List<Account>, renewed: Renewed, cursor: String?): Page = when (s.kind) {
        // Tags and keywords come from several sources at once; the cursor carries each one's own.
        CustomSource.Kind.Tag -> when {
            cursor != null -> morePages(cursor) { key, c -> Links.tagPage(key, s.value, accounts, renewed, c) }
            s.servers.isNotEmpty() -> firstPages(serverKeys(s).ifEmpty { error("None of those servers answer${s.networks.takeIf { it.isNotEmpty() }?.let { n -> " for " + n.joinToString { it.label } }.orEmpty()}.") }) { key ->
                Links.tagPage(key, s.value, accounts, renewed, null)
            }
            else -> {
                val next = ConcurrentHashMap<String, String>()
                val (posts, errors) = Links.tag(s.value, accounts, renewed, only(s)) { key, page -> page.next?.let { next[key] = it } }
                if (posts.isEmpty() && errors.isNotEmpty()) error(errors.first())
                Page(posts, joinCursors(next))
            }
        }
        CustomSource.Kind.Keyword -> when {
            cursor != null -> morePages(cursor) { key, c -> keyword(key, s.value, accounts, renewed, c) }
            s.servers.isNotEmpty() -> firstPages(serverKeys(s)) { key -> keyword(key, s.value, accounts, renewed, null) }
            else -> {
                val r = Social.search(s.value, accounts, renewed, only(s))
                if (r.posts.isEmpty() && r.errors.isNotEmpty()) error(r.errors.first())
                Page(r.posts, joinCursors(r.next.mapKeys { it.key.name }))
            }
        }
        CustomSource.Kind.Person -> {
            val ref = resolvePerson(s.value, accounts)
            val a = accounts.firstOrNull { it.network == ref.network && it.host == ref.host } ?: accounts.firstOrNull { it.network == Network.Bluesky && ref.network == Network.Bluesky }
            Social.profilePosts(ref, a, renewed, cursor)
        }
        CustomSource.Kind.Community -> {
            val name = s.value.removePrefix("c/").removePrefix("!")
            val a = accounts.firstOrNull { it.network == Network.Lemmy }
            Paged.lemmy(a?.host ?: name.substringAfter('@'), "community_name=${enc(name)}&sort=New", a?.token, a?.key, cursor)
        }
        CustomSource.Kind.Server -> {
            val host = cleanHost(s.value)
            when (val n = software(host)) {
                Network.Pixelfed -> accounts.firstOrNull { it.network == n && it.host == host }
                    ?.let { a -> Paged.mastodon(n, host, "/api/v1/timelines/public?local=true&limit=30", a.token, a.key, cursor) }
                    ?: if (cursor == null) Pixelfed.trending(host) else Page(emptyList(), null)
                Network.Mastodon, Network.Friendica -> Paged.mastodon(n, host, "/api/v1/timelines/public?local=true&limit=30", null, null, cursor)
                // Hubzilla has no public timeline; its public forums stand in for the hub.
                Network.Hubzilla -> if (cursor == null) Groups.hubzillaPublic(null).let { p -> p.copy(posts = p.posts.filter { it.host == host }, next = null) } else Page(emptyList(), null)
                Network.Misskey -> Paged.misskey(host, "notes/local-timeline", buildJsonObject { put("limit", 30) }, null, cursor)
                Network.Lemmy -> Paged.lemmy(host, "type_=Local&sort=New", null, null, cursor)
                Network.PeerTube -> Paged.peertube(host, "videos?isLocal=true&sort=-publishedAt", null, null, cursor)
                else -> error("$host isn't a server ${Brand.NAME} can read a timeline from.")
            }
        }
    }
}
