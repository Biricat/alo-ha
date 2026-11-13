package app.marumaru

/**
 * One account's new notifications for the phone's or computer's notification list: what arrived since the last check,
 * minus what comment rules removed and what blocks and mutes hide. Timed checks, push wake-ups and streaming all use it.
 */
object InboxCheck {
    private val seen by lazy { keyValues("push") }

    /** New notifications for [a]; the first check only records where things are, so installing doesn't flood the list. */
    suspend fun fresh(a: Account): List<Notice> {
        // Blocks and mutes (yours and your accounts') apply to notifications too.
        val filter = keyValues("home").getString("filter", null)
            ?.let { runCatching { json.decodeFromString(FilterSpec.serializer(), it) }.getOrNull() } ?: FilterSpec()
        val notices = Social.notifications(a)
        val since = seen.getLong(a.key, -1)
        val newest = notices.maxOfOrNull { it.at.toEpochMilliseconds() } ?: return emptyList()
        val fresh = if (since >= 0) notices.filter { it.at.toEpochMilliseconds() > since } else emptyList()
        seen.edit { putLong(a.key, maxOf(newest, since)) }
        val removed = runCatching { CommentGuard.check(a, fresh) }.getOrDefault(emptySet())
        return fresh.filter { it.post?.id !in removed && !filter.hidesNotice(it) }
    }
}
