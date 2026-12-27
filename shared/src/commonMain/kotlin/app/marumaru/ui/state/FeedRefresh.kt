package app.marumaru.ui.state

import app.marumaru.ai.Classify
import app.marumaru.model.Post

/** Cached checks must restore the actual labels and cover before the first eligible frame. */
internal fun Post.preparePictures(saved: Classify.Saved?, showSensitive: Boolean): Post =
    if (saved == null) copy(picturesPending = true)
    else copy(picturesPending = false, imageLabels = saved.imageLabels, nudity = saved.nudity,
        covered = saved.nudity && !showSensitive, unchecked = false)

/** A delayed check owns picture fields only. Never replace a newer edit, reaction or audience. */
internal fun Post.applyPictureResult(done: Post): Post {
    if (id != done.id || network != done.network || host != done.host || via != done.via || media != done.media) return this
    if (!picturesPending && !unchecked) return if (done.imageLabels.isEmpty()) this else copy(imageLabels = done.imageLabels)
    return copy(picturesPending = false, imageLabels = done.imageLabels, nudity = done.nudity,
        covered = done.covered, unchecked = done.unchecked)
}

/**
 * One refresh owns one generation. Calls from the main dispatcher merge into the latest state, never
 * into a snapshot taken before a suspension. Each host supplies its cursor only after its last chunk.
 */
internal class FeedRefresh(
    private val version: Int, initial: List<Post> = emptyList(), private val keepIfEmpty: Boolean = false,
) {
    private val received = mutableSetOf<String>()
    private val finished = mutableSetOf<String>()

    fun answered(key: String) = key in finished
    private var original = initial.associateBy { it.id }
    private var advanced = false
    private var leadSource: String? = null
    private var succeeded = false

    enum class RecommendationNotice { CaughtUp, NoNewSuggestions }

    /** A reader can see the fast host's entire batch before the last host replies.
     * Only a pull that never advanced can report an empty result. */
    fun recommendationNotice(state: FeedState, visible: Boolean, unread: Int): RecommendationNotice? {
        if (!visible || unread != 0 || advanced || !succeeded || version != state.version) return null
        if (!state.loaded || state.loading || state.loadingMore || state.errors.isNotEmpty() ||
            state.pageFailures.isNotEmpty() || state.posts.isEmpty() || state.posts.any { it.picturesPending }
        ) return null
        // Repeating first pages tell us nothing about unread recommendations on older pages.
        return if (state.hasMore) RecommendationNotice.NoNewSuggestions else RecommendationNotice.CaughtUp
    }

    /** Disk can finish after the first request starts but before a server responds. */
    fun restored(posts: List<Post>) {
        if (received.isEmpty() && original.isEmpty()) original = posts.associateBy { it.id }
    }

    fun arrive(
        state: FeedState, posts: List<Post>, ready: Set<String>, now: Long, source: String? = null,
        keepPrevious: (Post) -> Boolean = { true },
    ): FeedState {
        if (version != state.version || posts.isEmpty()) return state
        val batch = posts.filter { received.add(it.id) }
        if (batch.isEmpty()) return state
        val first = !advanced && batch.any { it.id in ready && it.id !in original }
        if (first) {
            advanced = true
            if (original.isNotEmpty() && !keepIfEmpty) leadSource = source
        }
        // The first twelve text rows can render immediately. Keep the rest of that same
        // response together above cached rows, even if a different host finishes in between.
        val leading = source != null && source == leadSource
        val prefix = if (leading) batch.takeWhile { it.id !in original } else emptyList()
        if (prefix.size < batch.size && leading) leadSource = null
        // A slow host may have begun with the same posts. Keep existing interactions and completed
        // checks on overlapping rows when a later batch lands.
        val merged = when {
            first -> {
                // Only a row unchanged since the request began can be replaced by its server copy.
                val changed = state.posts.filter { original[it.id] !== it }.mapTo(hashSetOf()) { it.id }
                batch.filterNot { it.id in changed } + state.posts.filter(keepPrevious)
            }
            // Check incoming pictures near the top, but keep existing public copies first.
            !advanced -> {
                val (pending, hidden) = batch.filterNot { it.id in original }.partition { it.picturesPending }
                pending + state.posts + hidden
            }
            prefix.isNotEmpty() -> {
                val at = state.posts.indexOfLast { it.id in state.leadIds } + 1
                if (at == 0) state.posts + batch
                else state.posts.take(at) + prefix + state.posts.drop(at) + batch.drop(prefix.size)
            }
            else -> state.posts + batch
        }
        return state.copy(
            posts = merged.distinctBy { it.id },
            leadIds = if (prefix.isEmpty()) state.leadIds else state.leadIds + prefix.map { it.id },
            loading = state.loading && !first,
            loaded = state.loaded || first,
            updatedAt = if (first) now else state.updatedAt,
        )
    }

    fun checked(state: FeedState, ready: Set<String>, now: Long): FeedState {
        if (version != state.version || advanced || ready.none { it in received && it !in original }) return state
        advanced = true
        return state.copy(loading = false, loaded = true, updatedAt = now)
    }

    fun sourceDone(state: FeedState, key: String, next: String?, newest: String? = null): FeedState {
        if (version != state.version) return state
        finished += key
        succeeded = true
        return state.copy(
            next = if (next == null) state.next else state.next + (key to next),
            newest = if (newest.isNullOrBlank()) state.newest else state.newest + (key to newest),
        )
    }

    fun finish(state: FeedState, now: Long): FeedState {
        if (version != state.version) return state
        val empty = received.isEmpty() && state.errors.isEmpty()
        return state.copy(
            posts = if (empty && !keepIfEmpty) state.posts.filterNot { it.id in original } else state.posts,
            loading = false, loaded = true,
            updatedAt = if (succeeded || empty) now else state.updatedAt,
        )
    }
}
