package app.marumaru

/** One network's code. Every operation suspends; a part the network doesn't have is null. */
interface NetworkClient {
    /** Feeds, threads, profiles, search, likes, reposts, follows and publishing. Null for messaging-only networks. */
    val timeline: Timeline?

    /** [a]'s notifications, newest first; with [older], the page before that one (empty when the network can't page back). */
    suspend fun notifications(a: Account, older: Notice?): List<Notice>
}

/** [p]'s id on [a]'s server: its own id there, else looked up through federation. */
suspend fun Timeline.idOn(a: Account, p: Post) = if (p.host == a.host) p.nativeId else resolvePost(a, p)

interface Timeline {
    /** [p]'s id on [a]'s server, looked up through federation when the post lives elsewhere. */
    suspend fun resolvePost(a: Account, p: Post): String

    suspend fun like(a: Account, p: Post, on: Boolean): Post
    suspend fun repost(a: Account, p: Post, on: Boolean): Post
    suspend fun follow(a: Account, person: Person, on: Boolean): Person

    suspend fun thread(p: Post, a: Account?): Thread

    /** One page of replies to [p]; [cursor] is the previous page's [Thread.next]. */
    suspend fun moreReplies(p: Post, a: Account?, cursor: String?): Pair<List<Pair<Post, Int>>, String?>

    suspend fun profile(ref: ProfileRef, a: Account?, withPosts: Boolean): Profile
    suspend fun profilePosts(ref: ProfileRef, a: Account?, cursor: String?): Page

    /** Search on [host]; [a] is given only when it lives there. */
    suspend fun searchPosts(host: String, a: Account?, q: String, cursor: String?): Page
    suspend fun searchPeople(host: String, a: Account?, q: String): List<Person>

    /** Publishes [d] (already checked; cross-network quotes already turned into links). [reply] is the parent's id on [a]'s server. */
    suspend fun publish(a: Account, d: Draft, reply: String?): Post?
    suspend fun edit(a: Account, p: Post, d: Draft)
}
