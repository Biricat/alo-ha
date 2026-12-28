package app.marumaru.ui.state

import app.marumaru.model.Post

/**
 * One refresh owns one generation. Calls from the main dispatcher merge into the latest state, never
 * into a snapshot taken before a suspension. Each host supplies its cursor only after its last chunk.
 */
internal class FeedRefresh(private val version: Int, private val keepIfEmpty: Boolean = false) {
    private val received = mutableSetOf<String>()
    private val oldIds = mutableSetOf<String>()
    private var advanced = false
    private var succeeded = false

    fun arrive(
        state: FeedState, posts: List<Post>, ready: Set<String>, now: Long,
        keepPrevious: (Post) -> Boolean = { true },
    ): FeedState {
        if (version != state.version || posts.isEmpty()) return state
        if (received.isEmpty()) state.posts.mapTo(oldIds) { it.id }
        val batch = posts.filter { received.add(it.id) }
        if (batch.isEmpty()) return state
        val first = !advanced && batch.any { it.id in ready && it.id !in oldIds }
        if (first) advanced = true
        // A slow host may have begun with the same posts. Keep existing interactions and completed
        // checks on overlapping rows when a later batch lands.
        val merged = when {
            first -> batch + state.posts.filter(keepPrevious)
            !advanced -> batch.filterNot { it.id in oldIds } + state.posts
            else -> state.posts + batch
        }
        return state.copy(
            posts = merged.distinctBy { it.id },
            loading = state.loading && !first,
            loaded = state.loaded || first,
            updatedAt = if (first) now else state.updatedAt,
        )
    }

    fun checked(state: FeedState, ready: Set<String>, now: Long): FeedState {
        if (version != state.version || advanced || ready.none { it in received && it !in oldIds }) return state
        advanced = true
        return state.copy(loading = false, loaded = true, updatedAt = now)
    }

    fun sourceDone(state: FeedState, key: String, next: String?): FeedState {
        if (version != state.version) return state
        succeeded = true
        return if (next == null) state else state.copy(next = state.next + (key to next))
    }

    fun finish(state: FeedState, now: Long): FeedState {
        if (version != state.version) return state
        val empty = received.isEmpty() && state.errors.isEmpty()
        return state.copy(
            posts = if (empty && !keepIfEmpty) emptyList() else state.posts,
            loading = false, loaded = true,
            updatedAt = if (succeeded || empty) now else state.updatedAt,
        )
    }
}
