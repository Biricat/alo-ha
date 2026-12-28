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

    private val latestUrl = if (Brand.REPO_ID.isEmpty()) {
        "https://api.github.com/repos/${Brand.REPO}/releases/latest"
    } else {
        "https://api.github.com/repositories/${Brand.REPO_ID}/releases/latest"
    }
    private val releaseApi = Regex("https://api[.]github[.]com/repos/([A-Za-z0-9-]+/[A-Za-z0-9_.-]+)/releases/[0-9]+")

    val supported get() = Brand.UPDATES && Brand.REPO.isNotEmpty() && deviceAbis().isNotEmpty()

    /** The newest published release (GitHub leaves out drafts and pre-releases), or null when there's none for this phone. */
    fun latest(): Release? = try {
        pick(get(latestUrl), deviceAbis())
    } catch (e: HttpError) {
        if (e.code == 404) null else throw e // 404: nothing released yet
    }

    /** The APK in [release] for the first of [abis] (best first) it has one for; named `…-<abi>.apk`. */
    fun pick(release: JsonElement?, abis: List<String>): Release? {
        val tag = release["tag_name"].str ?: return null
        if (tag.isBlank() || '/' in tag || tag == "." || tag == "..") return null
        // Only the ID-pinned API response can supply a renamed owner. Never take it from an asset.
        val repo = if (Brand.REPO_ID.isEmpty()) Brand.REPO else {
            val api = release["url"].str ?: return null
            releaseApi.matchEntire(api)?.groupValues?.get(1) ?: return null
        }
        val prefix = "https://github.com/$repo/releases/download/$tag/"
        val urls = release["assets"].list.mapNotNull { it["browser_download_url"].str }.filter {
            it.startsWith(prefix) && it.substring(prefix.length).none { c -> c in "/?#" }
        }
        return abis.firstNotNullOfOrNull { abi ->
            urls.firstOrNull { it.endsWith("-$abi.apk") }?.let { Release(tag.removePrefix("v"), it) }
        }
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
