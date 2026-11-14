package app.marumaru

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

/**
 * Nostr: signed events on relays, no servers. An account is a key: with its private key (nsec) it can post, react,
 * follow and message; with only the public key it reads. Lists (follows, mutes) are replaceable events.
 */
object NostrClient : NetworkClient, Timeline, Discovery {
    override val timeline get() = this
    override val discovery get() = this
    override val signIn get() = NostrSignIn
    override val moderation get() = NostrModeration
    override val messages get() = NostrMessages
    override val account get() = NostrAccount
    override val federation get() = Federation.Nostr

    override fun capabilities(a: Account?) = Capabilities(
        nativeQuotes = true, threads = true, connections = true, maxImages = 0, uploadsImages = false,
        canWrite = a == null || a.secret != null,
    )

    /** A page of notes, newest first: older ones via until = just before the oldest note seen. */
    internal suspend fun page(filter: String, via: String?, skipBots: Boolean, cursor: String?): Page {
        val f = if (cursor == null) filter else filter.trimEnd().dropLast(1) + ""","until":$cursor}"""
        val posts = nostrFeed(f, via, skipBots)
        return Page(posts, posts.minOfOrNull { it.createdAt.epochSeconds }?.let { (it - 1).toString() })
    }

    /** Who [pubkey] follows, from their newest contact list. */
    suspend fun follows(pubkey: String): List<String> =
        nostrQuery("""{"kinds":[3],"authors":["$pubkey"],"limit":1}""")
            .maxByOrNull { it["created_at"].str?.toLongOrNull() ?: 0 }
            ?.let { e -> e["tags"].list.filter { it[0].str == "p" }.mapNotNull { it[1].str }.filter { nostrPubkeyHex(it) != null } }
            .orEmpty()

    /** Events are the same everywhere; ids need no lookup. */
    override suspend fun resolvePost(a: Account, p: Post) = p.nativeId

    override suspend fun findPerson(host: String, handle: String, via: String?) =
        handle.removePrefix("@").let { h -> ProfileRef(Network.Nostr, "relays", nostrPubkeyHex(h) ?: h, null) }

    override suspend fun like(a: Account, p: Post, on: Boolean): Post {
        val key = a.nostrSecret()
        return if (on) {
            val e = NostrSign.event(key, 7, "+", listOf(listOf("e", p.nativeId), listOf("p", p.authorId)))
            NostrSign.publish(e)
            p.copy(liked = true, likeRef = e["id"].str)
        } else {
            p.likeRef?.let { NostrSign.publish(NostrSign.event(key, 5, "", listOf(listOf("e", it)))) }
            p.copy(liked = false, likeRef = null)
        }
    }

    override suspend fun repost(a: Account, p: Post, on: Boolean): Post {
        require(on) { "Nostr reposts can't be undone from here." }
        NostrSign.publish(NostrSign.event(a.nostrSecret(), 6, "", listOf(listOf("e", p.nativeId), listOf("p", p.authorId))))
        return p.copy(reposted = true)
    }

    override suspend fun follow(a: Account, person: Person, on: Boolean): Person {
        NostrSign.updateList(a.nostrSecret(), 3) { tags -> tags.filterNot { it.getOrNull(0) == "p" && it.getOrNull(1) == person.id } + if (on) listOf(listOf("p", person.id)) else emptyList() }
        return person.copy(isFollowing = on)
    }

    // ---------- feeds ----------

    override suspend fun home(a: Account, cursor: String?): Page {
        val follows = follows(a.token)
        if (follows.isEmpty()) error("Couldn't find who this key follows on your relays. Follow someone, or add the relays you use in Settings.")
        // shortcut: newest 250 follows only, to keep the relay filter small; page through the rest later.
        return page("""{"kinds":[1],"authors":${jsonList(follows.take(250))},"limit":50}""", a.key, skipBots = false, cursor)
    }

    override suspend fun popular(host: String, a: Account?, cursor: String?) = page("""{"kinds":[1],"limit":80}""", null, skipBots = true, cursor)

    /** Relays aren't servers with their own timelines. */
    override suspend fun local(host: String, a: Account?, cursor: String?) = Page(emptyList(), null)

    override suspend fun tag(host: String, a: Account?, tag: String, cursor: String?) =
        page("""{"kinds":[1],"#t":[${jsonList(listOf(tag.lowercase()))}],"limit":40}""", a?.key, false, cursor)

    override suspend fun feeds(a: Account) = listOf(FeedSource(a.key, Network.Nostr, "global", "", "Global", "Latest notes on public relays"))
    override suspend fun feed(f: FeedSource, a: Account, cursor: String?) = page("""{"kinds":[1],"limit":80}""", a.key, skipBots = true, cursor)
    override suspend fun ownId(a: Account) = a.token

    // ---------- your notes ----------

    override suspend fun delete(a: Account, p: Post) { NostrSign.publish(NostrSign.event(a.nostrSecret(), 5, "", listOf(listOf("e", p.nativeId)))) }

    // ---------- threads and people ----------

    override suspend fun thread(p: Post, a: Account?) = moreReplies(p, a, null).let { (down, next) -> Thread(emptyList(), p, down, next) }

    /** Oldest first on screen, but fetched newest first: the next page is the older replies. */
    override suspend fun moreReplies(p: Post, a: Account?, cursor: String?): Pair<List<Pair<Post, Int>>, String?> {
        val until = cursor?.let { ",\"until\":$it" }.orEmpty()
        val notes = nostrFeed("""{"kinds":[1],"#e":["${p.nativeId}"],"limit":50$until}""")
        return notes.sortedBy { it.createdAt }.map { it to 1 } to notes.minOfOrNull { it.createdAt.epochSeconds }?.let { (it - 1).toString() }
    }

    override suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile = coroutineScope {
        val posts = async { if (!withPosts) Page(emptyList(), null) else profilePosts(ref, a, null) }
        Profile(nostrPerson(ref.id, nostrProfiles(listOf(ref.id))[ref.id]), posts.await().posts, posts.await().next)
    }

    override suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?) =
        page("""{"kinds":[1],"authors":["${ref.id}"],"limit":40}""", ref.via ?: a?.key.takeIf { a?.host == ref.host }, false, cursor)

    override suspend fun connections(ref: ProfileRef, following: Boolean, a: Account?, cursor: String?): Pair<List<Person>, String?> {
        val keys = if (following) follows(ref.id) else nostrQuery("""{"kinds":[3],"#p":["${ref.id}"],"limit":500}""").mapNotNull { it["pubkey"].str }.distinct()
        val profiles = runCatching { nostrProfiles(keys.take(300)) }.getOrDefault(emptyMap())
        return keys.map { nostrPerson(it, profiles[it]) } to null
    }

    /** NIP-50 search needs a relay that supports it. */
    override suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?): Page {
        val until = cursor?.let { ""","until":$it""" }.orEmpty()
        val notes = nostrQuery("""{"kinds":[1],"search":${jsonList(listOf(q)).removeSurrounding("[", "]")},"limit":20$until}""", listOf("wss://relay.nostr.band"))
        val profiles = nostrProfiles(notes.mapNotNull { it["pubkey"].str }.toSet())
        val posts = notes.map { nostrPost(it, profiles[it["pubkey"].str], null) }
        return Page(posts, posts.minOfOrNull { it.createdAt.epochSeconds }?.let { (it - 1).toString() })
    }

    override suspend fun searchPeople(host: String, a: Account?, q: String) = emptyList<Person>()

    override suspend fun notifications(a: Account, older: Notice?): List<Notice> {
        val events = nostrQuery("""{"kinds":[1,6,7],"#p":["${a.token}"],"limit":40${older?.let { ",\"until\":${it.at.epochSeconds - 1}" } ?: ""}}""")
        val profiles = nostrProfiles(events.mapNotNull { it["pubkey"].str }.toSet())
        return events.filter { it["pubkey"].str != a.token }.map { e ->
            val pk = e["pubkey"].str.orEmpty()
            val kind = when (e["kind"].int) {
                6 -> NoticeKind.Repost
                7 -> NoticeKind.Reaction
                else -> if (e["tags"].list.any { it[0].str == "e" }) NoticeKind.Reply else NoticeKind.Mention
            }
            val note = if (e["kind"].int == 1) nostrPost(e, profiles[pk], a.key) else null
            Notice("${a.key}:${e["id"].str}", Network.Nostr, kind, nostrPerson(pk, profiles[pk]), note?.text ?: e["content"].str.orEmpty(), Instant.fromEpochSeconds(e["created_at"].str?.toLongOrNull() ?: 0), note)
        }
    }

    // ---------- publishing ----------

    override suspend fun publish(a: Account, d: Draft, reply: String?): Post? {
        val key = a.nostrSecret()
        val tags = buildList {
            d.replyTo?.let { parent ->
                val root = parent.replyRoot?.first
                if (root != null) add(listOf("e", root, "", "root"))
                add(listOf("e", parent.nativeId, "", if (root != null) "reply" else "root"))
                add(listOf("p", parent.authorId))
            }
            d.quote?.let { add(listOf("q", it.nativeId)); add(listOf("p", it.authorId)) }
            d.cw?.takeIf { it.isNotBlank() }?.let { add(listOf("content-warning", it)) }
            hashtag.findAll(d.text).forEach { add(listOf("t", it.groupValues[1].lowercase())) }
        }
        val content = d.text + (d.quote?.let { "\n\nnostr:" + bech32("note", it.nativeId) } ?: "")
        val e = NostrSign.event(key, 1, content, tags)
        NostrSign.publish(e)
        return Social.posted(a, e["id"].str, d, author = a.token)
    }

    override suspend fun edit(a: Account, p: Post, d: Draft) = error("Nostr posts can't be edited from here")

    // ---------- Discover ----------

    /** No trends: the latest notes on public relays, and the people who wrote them. */
    override fun page(b: DiscoverBuilder): () -> DiscoverPage {
        val first = b.soon(Page(emptyList(), null)) { popular("", b.account, null) }
        return {
            first.get().posts.let { posts ->
                DiscoverPage(people = posts.distinctBy { it.authorId }.take(15).map { Person(Network.Nostr, it.authorId, it.author, it.handle, it.avatar, "relays") }, posts = posts, next = first.get().next)
            }
        }
    }

    /** A key from an nsec (can post) or an npub or hex public key (read-only). */
    suspend fun addKey(input: String): Account {
        val secret = if (input.trim().startsWith("nsec")) nostrSecretHex(input) ?: error("That isn't a valid nsec.") else null
        val hex = secret?.let { NostrSign.pubkey(it) } ?: nostrPubkeyHex(input) ?: error("That isn't a valid npub, nsec or public key.")
        val profile = runCatching { nostrProfiles(listOf(hex))[hex] }.getOrNull()
        val name = profile["nip05"].str ?: profile["name"].str ?: "${input.trim().take(12)}…"
        return Account(Network.Nostr, "relays", name, hex, secret = secret)
    }

    /** A brand-new identity: a key made on this device, plus a profile so others see a name. */
    suspend fun create(name: String, about: String): Account {
        val secret = NostrSign.newSecret()
        val content = buildJsonObject { put("name", name.trim()); put("display_name", name.trim()); if (about.isNotBlank()) put("about", about.trim()) }.toString()
        NostrSign.publish(NostrSign.event(secret, 0, content))
        return Account(Network.Nostr, "relays", name.trim(), NostrSign.pubkey(secret), secret = secret)
    }
}

/** Reports (kind 1984) and the public mute list (kind 10000: people and words); Nostr has no blocks, so blocking mutes. */
object NostrModeration : ModerationPart {
    override val canMuteWords get() = true

    override suspend fun report(a: Account, x: Target, reason: ReportReason, comment: String, forward: Boolean) {
        val tags = listOfNotNull(listOf("p", x.authorId, reason.nostr), x.post?.let { listOf("e", it.nativeId, reason.nostr) })
        NostrSign.publish(NostrSign.event(a.nostrSecret(), 1984, comment.trim(), tags))
    }

    override suspend fun block(a: Account, x: Target, on: Boolean) = mute(a, x, on)

    override suspend fun mute(a: Account, x: Target, on: Boolean) {
        NostrSign.updateList(a.nostrSecret(), 10000) { tags -> tags.filterNot { it.getOrNull(0) == "p" && it.getOrNull(1) == x.authorId } + if (on) listOf(listOf("p", x.authorId)) else emptyList() }
    }

    override suspend fun muteWord(a: Account, word: String, on: Boolean) {
        NostrSign.updateList(a.nostrSecret(), 10000) { tags -> tags.filterNot { it.getOrNull(0) == "word" && it.getOrNull(1).equals(word, ignoreCase = true) } + if (on) listOf(listOf("word", word.lowercase())) else emptyList() }
    }

    override suspend fun blocks(a: Account): List<BlockEntry> {
        val list = NostrSign.latest(a.token, 10000)["tags"].list.filter { it[0].str == "p" }.mapNotNull { it[1].str }
        val profiles = runCatching { nostrProfiles(list) }.getOrDefault(emptyMap())
        return list.map { pk ->
            val person = nostrPerson(pk, profiles[pk])
            BlockEntry(BlockKind.Muted, person.name, person.handle) { mute(a, Target(Network.Nostr, a.host, pk, person.handle, person.handle), false) }
        }
    }

    /**
     * The public mute list (NIP-51): people, hashtags and words. shortcut: entries kept private (encrypted in the
     * list's content) aren't read; decrypt the content with the key when one is added.
     */
    override suspend fun synced(a: Account): AccountBlocks {
        val list = nostrQuery("""{"kinds":[10000],"authors":["${a.token}"],"limit":1}""").maxByOrNull { it["created_at"].str?.toLongOrNull() ?: 0 } ?: return AccountBlocks()
        val tags = list["tags"].list
        fun values(kind: String) = tags.filter { it[0].str == kind }.mapNotNull { it[1].str?.takeIf { v -> v.isNotBlank() } }
        return AccountBlocks(
            people = values("p").mapTo(HashSet()) { it.lowercase() },
            words = values("t").map { listOf(AccountBlocks.word("#$it", false)) } + values("word").map { listOf(AccountBlocks.word(it, true)) },
        )
    }
}

/**
 * Direct messages: NIP-17 gift wraps (kind 1059, from the DM relays people list in kind 10050) and old NIP-04 (kind 4)
 * merged into one history. Sending uses NIP-17 when everyone in the chat lists DM relays, otherwise NIP-04; never both.
 */
object NostrMessages : MessagesPart {
    /** Only the encrypted events are kept on disk ([stored]); they're opened on read, and remembered in memory. */
    override val cachePlain get() = false

    /** One message either way: who's in the chat besides me ([peers]), and whether I wrote it. */
    private class Dm(val id: String, val peers: List<String>, val mine: Boolean, val text: String?, val at: Long, val wrapped: Boolean)

    private const val EVENTS = "nostr-dm-events"
    private const val PEOPLE = "nostr-dm-people"
    private const val KEEP = 2000
    private val opened = SafeMap<String, Dm?>()

    private suspend fun myRelays(me: String) = Nip17.dmRelays(me).ifEmpty { nostrRelays }

    private fun stored(a: Account): List<JsonElement> = runCatching {
        Databases.cache.cacheQueries.cached(a.key, EVENTS).executeAsOneOrNull()?.let { json.parseToJsonElement(it.json).list }
    }.getOrNull().orEmpty()

    private const val WRAPS = 500
    private const val OLD = 200

    private fun at(e: JsonElement) = e["created_at"].str?.toLongOrNull() ?: 0

    /**
     * Gift wraps and NIP-04 events from the relays: the newest, added to the ones kept on disk, or (with [until], a
     * time in seconds) the page before it. The cursor is the oldest time a full answer reached.
     */
    private suspend fun fetched(a: Account, until: Long? = null): Chunk<JsonElement> = coroutineScope {
        val me = a.token
        val before = until?.let { ""","until":$it""" }.orEmpty()
        val wraps = async { runCatching { nostrQueryAll("""{"kinds":[1059],"#p":["$me"],"limit":$WRAPS$before}""", myRelays(me), Nip17.auth(a.nostrSecret())) }.getOrDefault(emptyList()) }
        val received = async { nostrQuery("""{"kinds":[4],"#p":["$me"],"limit":$OLD$before}""") }
        val sent = nostrQuery("""{"kinds":[4],"authors":["$me"],"limit":$OLD$before}""")
        val w = wraps.await(); val r = received.await()
        // Each full answer may have more before its oldest event; going on from the latest of those misses nothing.
        val next = listOf(w to WRAPS, r to OLD, sent to OLD).filter { (l, n) -> l.size >= n }.maxOfOrNull { (l, _) -> l.minOf(::at) - 1 }
        val fresh = (w + r + sent).distinctBy { it["id"].str }
        if (until != null) return@coroutineScope Chunk(fresh, next?.toString())
        Chunk((fresh + stored(a)).distinctBy { it["id"].str }.sortedByDescending(::at).take(KEEP).also { all ->
            runCatching { Databases.cache.cacheQueries.putCached(a.key, EVENTS, JsonArray(all).toString(), nowMillis()) }
        }, next?.toString())
    }

    /** Keeps an event just sent, so it shows before relays serve it back. */
    private fun keep(a: Account, e: JsonElement) {
        runCatching { Databases.cache.cacheQueries.putCached(a.key, EVENTS, JsonArray(listOf(e) + stored(a)).toString(), nowMillis()) }
    }

    private fun open(a: Account, e: JsonElement): Dm? = opened.getOrPut(a.key + e["id"].str) {
        val me = a.token
        val key = a.nostrSecret()
        if (e["kind"].str == "1059") Nip17.unwrap(key, e)?.let { r ->
            Dm(r.id, (r.to + r.author).distinct().filter { it != me }.sorted().ifEmpty { listOf(me) }, r.author == me, r.text, r.at, wrapped = true)
        } else {
            val mine = e["pubkey"].str == me
            val peer = if (mine) e["tags"].list.firstOrNull { it[0].str == "p" }?.get(1).str.orEmpty() else e["pubkey"].str.orEmpty()
            Dm(e["id"].str.orEmpty(), listOf(peer), mine, runCatching { NostrSign.decrypt(key, peer, e["content"].str.orEmpty()) }.getOrNull(), e["created_at"].str?.toLongOrNull() ?: 0, wrapped = false)
        }
    }

    // A message can come in several wraps (one per relay set); the rumor id is the same.
    private fun dms(a: Account, events: List<JsonElement>) = events.mapNotNull { open(a, it) }.distinctBy { it.id }

    private fun ref(peers: List<String>) = peers.joinToString(",")

    private suspend fun chats(a: Account, dms: List<Dm>, people: Map<String, Person>): List<Conversation> =
        dms.groupBy { ref(it.peers) }.map { (ref, list) ->
            val newest = list.maxBy { it.at }
            Conversation(a.key, Network.Nostr, ref, newest.peers.map { people[it] ?: nostrPerson(it, null) },
                newest.text ?: UserText.Str(Msg.EncryptedMessage).resolve(), Instant.fromEpochSeconds(newest.at), false,
                if (list.any { it.wrapped }) Privacy.Encrypted else Privacy.ContactsVisible)
        }.sortedByDescending { it.at }

    private fun storedPeople(a: Account): Map<String, Person> = runCatching {
        Databases.cache.cacheQueries.cached(a.key, PEOPLE).executeAsOneOrNull()?.let { json.decodeFromString<Map<String, Person>>(it.json) }
    }.getOrNull().orEmpty()

    override suspend fun cached(a: Account) = chats(a, dms(a, stored(a)), storedPeople(a))

    override suspend fun conversations(a: Account, cursor: String?): Chunk<Conversation> {
        val events = fetched(a, cursor?.toLongOrNull())
        val dms = dms(a, events.items)
        val keys = dms.flatMap { it.peers }.toSet()
        val people = runCatching { nostrProfiles(keys) }.getOrNull()?.mapValues { (pk, p) -> nostrPerson(pk, p) }?.also { people ->
            runCatching { Databases.cache.cacheQueries.putCached(a.key, PEOPLE, json.encodeToString(people), nowMillis()) }
        } ?: storedPeople(a)
        return Chunk(chats(a, dms, people), events.next)
    }

    private fun messagesOf(dms: List<Dm>, c: Conversation) = dms.filter { ref(it.peers) == c.ref }

    private suspend fun toMessages(dms: List<Dm>) = dms.map { Message(it.id, it.mine, it.text ?: UserText.Str(Msg.CouldntDecrypt).resolve(), Instant.fromEpochSeconds(it.at)) }.sortedBy { it.at }

    override suspend fun cachedMessages(a: Account, c: Conversation) = toMessages(messagesOf(dms(a, stored(a)), c))

    override suspend fun messages(a: Account, c: Conversation, cursor: String?) =
        fetched(a, cursor?.toLongOrNull()).let { events -> Chunk(toMessages(messagesOf(dms(a, events.items), c)), events.next) }

    override suspend fun send(a: Account, c: Conversation, text: String) = coroutineScope {
        val key = a.nostrSecret()
        val peers = c.ref.split(",").filter { it.isNotBlank() }
        val relays = peers.map { p -> async { p to Nip17.dmRelays(p) } }.map { it.await() }
        if (relays.all { it.second.isNotEmpty() }) {
            val sends = relays.map { (p, r) -> async { NostrSign.publish(Nip17.wrap(key, peers, p, text), r) } } +
                // A copy wrapped for me, so what I sent stays in my history on every device.
                async { Nip17.wrap(key, peers, a.token, text).let { mine -> keep(a, mine); NostrSign.publish(mine, myRelays(a.token)) } }
            sends.forEach { it.await() }
        } else {
            require(peers.size == 1) { UserText.Str(Msg.GroupNeedsDmRelays).resolve() }
            NostrSign.event(key, 4, NostrSign.encrypt(key, peers[0], text), listOf(listOf("p", peers[0]))).let { e -> keep(a, e); NostrSign.publish(e) }
        }
    }

    override suspend fun start(a: Account, person: Person) = Conversation(a.key, Network.Nostr, person.id, listOf(person), "", kotlin.time.Clock.System.now(), false,
        if (Nip17.dmRelays(person.id).isNotEmpty()) Privacy.Encrypted else Privacy.ContactsVisible)
}

/** Your profile is a kind-0 event; pictures are links, not uploads. */
object NostrAccount : AccountPart {
    private suspend fun publishProfile(a: Account, changes: Map<String, String>) {
        val key = a.nostrSecret()
        val old = NostrSign.latest(a.token, 0)?.let { e ->
            runCatching { json.parseToJsonElement(e["content"].str.orEmpty()) as JsonObject }.getOrNull() ?: error("Couldn't read your current Nostr profile, so it was left as it is.")
        } ?: JsonObject(emptyMap())
        NostrSign.publish(NostrSign.event(key, 0, JsonObject(old + changes.mapValues { JsonPrimitive(it.value) }).toString()))
    }

    override suspend fun updateProfile(a: Account, name: String, bio: String) = publishProfile(a, mapOf("name" to name, "display_name" to name, "about" to bio))

    /** Nostr takes image links ([setImages]); uploads have nowhere to go. */
    override suspend fun updateImages(a: Account, avatar: ByteArray?, banner: ByteArray?) {}

    suspend fun setImages(a: Account, picture: String, banner: String) = publishProfile(a, mapOf("picture" to picture, "banner" to banner))
}

/** Nostr has no servers to sign in to: "signing in" adds a key (an nsec to post, or an npub to read). */
object NostrSignIn : SignInPart {
    override suspend fun signIn(host: String, user: String, password: String, code: String?) = NostrClient.addKey(user)
}

// Compiled once, not on every call.
private val hashtag = Regex("""(?:^|\s)#([\p{L}\p{N}_]+)""")
