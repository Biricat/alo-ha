package app.marumaru

/** Feeds kept in the cache database, so Home opens on what you saw last while fresh posts load. */
object FeedCache {
    /** Newest kept per feed. */
    const val KEEP = AppConfig.FEED_KEEP

    /** [limit] posts of [feed] from [offset], in order; empty when there's nothing saved (or it can't be read). */
    fun load(feed: String, limit: Long, offset: Long = 0): List<Post> = runCatching {
        Databases.cache.cacheQueries.feedPosts(feed, limit, offset).executeAsList().mapNotNull { runCatching { json.decodeFromString<Post>(it) }.getOrNull() }
    }.getOrDefault(emptyList())

    /** Replaces [feed]'s saved order with [posts] (the newest [KEEP]); each post is kept under the account that fetched it. */
    fun save(feed: String, posts: List<Post>) {
        runCatching {
            val q = Databases.cache.cacheQueries
            val now = nowMillis()
            q.transaction {
                q.clearFeed(feed)
                posts.take(KEEP).forEachIndexed { i, p ->
                    val account = p.via.orEmpty()
                    q.putPost(account, p.id, p.network.name, p.host, p.createdAt.toEpochMilliseconds(), json.encodeToString(p), now)
                    q.putItem(account, feed, i.toLong(), p.id)
                }
            }
        }
    }

    /** Everything [accountKey] fetched: its posts, feed rows, cursors, notifications and cached lookups. */
    fun forget(accountKey: String) {
        runCatching {
            val q = Databases.cache.cacheQueries
            q.transaction {
                q.forgetAccountPosts(accountKey)
                q.forgetAccountItems(accountKey)
                q.forgetAccountCursors(accountKey)
                q.forgetAccountNotices(accountKey)
                q.forgetAccountCache(accountKey)
            }
        }
        runCatching { Databases.user.userQueries.deleteDraftsOf(accountKey) }
    }
}
