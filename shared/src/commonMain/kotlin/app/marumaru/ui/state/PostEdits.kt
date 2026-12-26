package app.marumaru.ui.state

import app.marumaru.model.Account
import app.marumaru.model.Post

/**
 * One queue per post, owned by the main thread. Each tap records its desired state, not a toggle.
 * Replaying the remaining edits on the last confirmed post keeps later taps visible after a failure.
 */
internal class PostEdits(initial: Post) {
    class Edit(val accountKey: String, val apply: (Post) -> Post, val send: (Account, Post) -> Post)
    private val pending = ArrayDeque<Edit>()
    var confirmed = initial
        private set

    val next get() = pending.firstOrNull()
    val visible get() = pending.fold(confirmed) { p, edit -> edit.apply(p) }

    fun enqueue(edit: Edit) = pending.addLast(edit)

    fun finish(response: Post?) {
        val edit = pending.removeFirst()
        if (response != null) {
            // Most servers acknowledge without returning counts. Keep our count change, plus any
            // new record identifiers needed for undo and the poll totals returned by the server.
            confirmed = edit.apply(confirmed).copy(
                likeRef = response.likeRef, repostRef = response.repostRef, poll = response.poll,
            )
        }
    }
}

internal fun Post.withLike(on: Boolean): Post = if (liked == on) this else copy(
    liked = on, appreciations = appreciations?.plus(if (on) 1 else -1)?.coerceAtLeast(0),
)

internal fun Post.withRepost(on: Boolean): Post = if (reposted == on) this else copy(
    reposted = on, forwards = forwards?.plus(if (on) 1 else -1)?.coerceAtLeast(0),
)

internal fun Post.withLemmyVote(vote: Int): Post {
    val was = if (liked) 1 else if (disliked) -1 else 0
    if (vote == was) return this
    fun Int?.moved(on: Boolean, before: Boolean) = this?.plus((if (on) 1 else 0) - (if (before) 1 else 0))?.coerceAtLeast(0)
    return copy(
        liked = vote == 1, disliked = vote == -1,
        upvotes = upvotes.moved(vote == 1, was == 1), downvotes = downvotes.moved(vote == -1, was == -1),
        appreciations = appreciations?.plus(vote - was),
    )
}
