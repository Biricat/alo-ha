package app.marumaru.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import app.marumaru.platform.nowMillis
import kotlin.math.ceil

/** A page may make progress on the server without adding visible rows. */
data class PageInfo(val hasNext: Boolean, val latencyMs: Long? = null, val round: Int = 0, val active: Boolean = true)

internal data class PageViewport(val first: Int, val last: Int, val total: Int, val columns: Int, val backward: Boolean)

/** Estimate distance in *rows*, so the same model works with one or three columns. */
internal class PageLookahead {
    private var first = -1
    private var changedAt = 0L
    private var rate = 0.0
    private var forwardSteps = 0
    private var furthest = 0
    private var requested = 0

    var manual by mutableStateOf(false)
        private set

    fun shouldRequest(view: PageViewport, now: Long, latencyMs: Long?, saving: Boolean): Boolean {
        val row = view.first / view.columns
        val elapsed = now - changedAt
        if (first < 0 || row < first || elapsed !in 0L..1_000L || view.backward) {
            rate = 0.0
            forwardSteps = 0
        } else if (row > first) {
            forwardSteps++
            val speed = (row - first).toDouble() / elapsed.coerceAtLeast(16)
            rate = if (rate == 0.0) speed else 0.6 * rate + 0.4 * speed
        }
        if (row != first) {
            first = row
            changedAt = now
        }
        if (row > furthest) {
            furthest = row
            requested = 0
        }
        // Do not chase an idle reader through empty, filtered or duplicate pages.
        manual = saving || requested >= 2
        if (manual || view.backward) return false
        val visible = ((view.last - view.first + view.columns) / view.columns).coerceAtLeast(1)
        val remaining = (view.total - view.last - 1).coerceAtLeast(0)
        val lead = if (rate == 0.0) 0 else {
            val travel = ceil(rate * ((latencyMs ?: 650L).coerceIn(100L, 3_000L) + 150)).toInt()
            // Two tall photos can fill a phone. At 120 ms per row a two-screen cap
            // would leave just 480 ms for a 700 ms page. Allow up to eight rows
            // after consecutive forward moves, without treating a lone jump as a fling.
            val limit = (visible * 2).coerceIn(if (forwardSteps >= 2) 8 else 3, 14)
            (travel + 1).coerceIn(1, limit)
        }
        if (remaining > lead * view.columns) return false
        requested++
        return true
    }
}

/** Layout changes while waiting are sampled again when the page completes. A footer alone
 * counts as an empty screen, while a list that hasn't been measured never triggers a fetch. */
@Composable
internal fun PageLookahead.Observe(
    info: PageInfo?, count: Int, loading: Boolean, saving: Boolean,
    more: (() -> Unit)?, viewport: () -> PageViewport?,
) {
    if (more == null || loading || info?.hasNext == false || info?.active == false || LocalCovered.current) return
    if (!LocalLifecycleOwner.current.lifecycle.currentStateAsState().value.isAtLeast(Lifecycle.State.RESUMED)) return
    val latest by rememberUpdatedState<() -> Unit>(more)
    val latency by rememberUpdatedState(info?.latencyMs)
    val window by rememberUpdatedState(viewport)
    LaunchedEffect(this, count, info?.round, saving) {
        snapshotFlow { window() }.collect { view ->
            if (view != null && shouldRequest(view, nowMillis(), latency, saving)) latest()
        }
    }
}
