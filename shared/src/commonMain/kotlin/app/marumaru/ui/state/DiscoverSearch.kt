package app.marumaru.ui.state

import app.marumaru.model.Network

/** Browse and search are separate. Null is a real chip choice (All), even on a network tab. */
internal data class DiscoverSearch(
    val text: String = "",
    val network: Network? = null,
    val attempt: Int = 0,
) {
    val active get() = text.isNotBlank()

    fun submit(query: String, browse: Network?) =
        DiscoverSearch(query.trim(), if (active) network else browse, attempt + 1)

    fun select(value: Network?) = if (value == network) this else copy(network = value, attempt = attempt + 1)
    fun clear() = DiscoverSearch(attempt = attempt + 1)
}
