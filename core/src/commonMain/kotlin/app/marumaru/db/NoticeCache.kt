package app.marumaru

/** Notifications kept in the cache database, so Inbox opens on them at once while fresh ones load. */
object NoticeCache {
    fun load(limit: Long = 300): List<Notice> = runCatching {
        Databases.cache.cacheQueries.notices(limit).executeAsList().mapNotNull { runCatching { json.decodeFromString<Notice>(it) }.getOrNull() }
    }.getOrDefault(emptyList())

    /** Replaces [accountKey]'s saved notifications with [notices]. */
    fun save(accountKey: String, notices: List<Notice>) {
        runCatching {
            val q = Databases.cache.cacheQueries
            q.transaction {
                q.forgetAccountNotices(accountKey)
                notices.forEach { n -> q.putNotice(n.id, accountKey, n.at.toEpochMilliseconds(), n.kind.name, json.encodeToString(n)) }
            }
        }
    }
}
