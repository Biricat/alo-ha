package app.marumaru.ui.screens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.marumaru.model.FilterSpec
import app.marumaru.model.Network
import app.marumaru.model.Showcase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private val communityAddress = Regex("""[\w.-]+@[\w-]+(?:\.[\w-]+)+""")

/** A local Lemmy id and a typed address can refer to the same community. */
internal fun groupKey(group: Showcase) = "${group.network}:${group.name.ifBlank { group.param }.lowercase()}"

/** One instance per query, owned by the sheet. Later matches append in arrival order. */
internal class GroupSearch(query: String, providers: List<Network>) {
    val term = query.trim().removePrefix("!").removePrefix("c/").removePrefix("@")
    var pending by mutableStateOf(if (term.isEmpty()) emptySet() else providers.toSet())
        private set
    var failed by mutableStateOf(emptySet<Network>())
        private set

    // A complete address works even before this server has heard of the community.
    private val direct = term.takeIf { Network.Lemmy in providers && communityAddress.matches(it) }
        ?.let { Showcase(Network.Lemmy, "community", it, it.substringAfter('@'), it, "c/$it", null, it) }
    private var matches by mutableStateOf(listOfNotNull(direct))

    fun results(filter: FilterSpec) = matches.filterNot(filter::hidesShowcase)

    suspend fun load(network: Network, find: suspend (Network, String) -> List<Showcase>) {
        if (network !in pending) return
        val found = try {
            find(network, term)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            currentCoroutineContext().ensureActive()
            failed += network
            pending -= network
            return
        }
        currentCoroutineContext().ensureActive()
        // Keep the direct row in its original position but use the real title, lock and server id.
        matches = (matches + found).associateBy(::groupKey).values.toList()
        pending -= network
    }

    fun retry(network: Network) {
        if (network !in failed) return
        failed -= network
        pending += network
    }
}
