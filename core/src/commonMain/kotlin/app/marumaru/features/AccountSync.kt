package app.marumaru

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlin.time.Instant

/**
 * Reads what an account has blocked and muted on its own network (in its own app, or here), so MaruMaru hides those
 * people, servers and words everywhere, not just in the timelines that server filters itself.
 */
object AccountSync {
    // shortcut: at most this many pages per list (thousands of entries); enough for nearly everyone, raise if not.
    const val PAGES = AppConfig.ACCOUNT_SYNC_PAGES

    /** Null when the network keeps no such lists (Hubzilla, private networks). Throws when the server can't be reached. */
    suspend fun fetch(a: Account): AccountBlocks? = a.network.client.moderation?.synced(a)

    fun address(acct: String?, host: String) = acct.orEmpty().removePrefix("@").lowercase().let { if ('@' in it) it else "$it@$host" }
}
