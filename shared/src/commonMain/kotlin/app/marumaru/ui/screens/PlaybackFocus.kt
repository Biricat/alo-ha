package app.marumaru.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember

/** One owner per app window. All operations run on the UI thread. */
internal class PlaybackFocus {
    private var owner: Session? = null

    inner class Session(
        private val start: (resume: Boolean) -> Unit,
        private val stop: () -> Boolean,
    ) {
        private var resume = true
        val active get() = owner === this

        fun enter() {
            if (active) return
            // Pause and checkpoint first, before the next player reads the saved position.
            owner?.leave()
            owner = this
            start(resume)
        }

        fun leave() {
            if (!active) return
            owner = null
            resume = stop()
        }
    }
}

/** A late URL can prepare a player. Only a visible surface can ask it to play. */
@Composable
internal fun playbackSession(
    focus: PlaybackFocus,
    player: Any,
    active: Boolean,
    start: (Boolean) -> Unit,
    stop: () -> Boolean,
): PlaybackFocus.Session {
    val session = remember(focus, player) { focus.Session(start, stop) }
    if (active) DisposableEffect(session) {
        session.enter()
        onDispose { session.leave() }
    }
    return session
}
