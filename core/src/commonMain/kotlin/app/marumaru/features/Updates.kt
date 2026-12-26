package app.marumaru.features

import app.marumaru.config.Brand
import app.marumaru.net.HttpError
import app.marumaru.net.get
import app.marumaru.net.list
import app.marumaru.net.str
import app.marumaru.platform.deviceAbis
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** New versions from the project's GitHub releases, for people who installed the APK from there. Android only. */
object Updates {
    /** [url] is the APK for this phone. */
    @Serializable
    data class Release(val version: String, val url: String)

    private const val LATEST = "https://api.github.com/repos/${Brand.REPO}/releases/latest"
    private const val DOWNLOADS = "https://github.com/${Brand.REPO}/releases/download/"

    val supported get() = Brand.UPDATES && Brand.REPO.isNotEmpty() && deviceAbis().isNotEmpty()

    /** The newest published release (GitHub leaves out drafts and pre-releases), or null when there's none for this phone. */
    fun latest(): Release? = try {
        pick(get(LATEST), deviceAbis())
    } catch (e: HttpError) {
        if (e.code == 404) null else throw e // 404: nothing released yet
    }

    /** The APK in [release] for the first of [abis] (best first) it has one for; named `…-<abi>.apk`. */
    fun pick(release: JsonElement?, abis: List<String>): Release? {
        val version = release["tag_name"].str?.removePrefix("v") ?: return null
        val urls = release["assets"].list.mapNotNull { it["browser_download_url"].str }.filter { it.startsWith(DOWNLOADS) }
        return abis.firstNotNullOfOrNull { abi -> urls.firstOrNull { it.endsWith("-$abi.apk") } }?.let { Release(version, it) }
    }

    /** Whether version [a] comes after [b], number by number ("0.10.0" after "0.9.1"). */
    fun isNewer(a: String, b: String): Boolean {
        fun parts(v: String) = v.removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val (x, y) = parts(a) to parts(b)
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrNull(i) ?: 0) - (y.getOrNull(i) ?: 0)
            if (d != 0) return d > 0
        }
        return false
    }
}
