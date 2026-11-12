package app.marumaru

import kotlinx.serialization.json.JsonElement

/**
 * Moves what older versions kept in JSON files and settings into the databases, once. Each old file or setting is
 * deleted only after its import has committed, so a crash part-way just imports the rest next launch.
 */
object Migration {
    /** Completes once [run] has finished (imported or not), so the first reads see what was imported. */
    val done = kotlinx.coroutines.CompletableDeferred<Unit>()

    /** Video progress, drafts and the old feeds folder: where they were kept. */
    fun run(home: KeyValues = keyValues("home"), settings: KeyValues = keyValues("settings"), files: String = filesDir(), cache: String = cacheDir()) {
        try { import(home, settings, files, cache) } finally { done.complete(Unit) }
    }

    private fun import(home: KeyValues, settings: KeyValues, files: String, cache: String) {
        val user = Databases.user.userQueries
        val now = nowMillis()
        fun importFile(name: String, block: (String) -> Unit) {
            val path = joinPath(files, name)
            val text = readFileText(path) ?: return
            runCatching { user.transaction { block(text) } }.onSuccess { deleteFile(path) }
        }
        // Oldest first in the file; later lines get later times so the newest stay newest.
        importFile("seen.txt") { t -> t.lines().filter { it.isNotBlank() }.forEachIndexed { i, id -> user.markSeen(id, now - 1_000_000 + i) } }
        importFile("translations.json") { t ->
            json.decodeFromString<Map<String, String>>(t).entries.forEachIndexed { i, (k, v) ->
                user.putTranslation(k.substringBeforeLast('|'), k.substringAfterLast('|'), v, now - 1_000_000 + i)
            }
        }
        importFile("labels.json") { t ->
            json.decodeFromString<Map<String, JsonElement>>(t).entries.forEachIndexed { i, (k, v) -> user.putLabel(k, v.toString(), now - 1_000_000 + i) }
        }
        importFile("languages.json") { t -> json.decodeFromString<Map<String, String>>(t).forEach { (id, lang) -> user.putLang(id, lang) } }
        joinPath(files, "software.json").let { path ->
            val text = readFileText(path) ?: return@let
            runCatching {
                val c = Databases.cache.cacheQueries
                c.transaction { json.decodeFromString<Map<String, String>>(text).forEach { (h, n) -> c.putCached("", "software|$h", n, now) } }
            }.onSuccess { deleteFile(path) }
        }
        home.getString("drafts", null)?.let { t ->
            runCatching {
                user.transaction {
                    json.decodeFromString<List<JsonElement>>(t).forEachIndexed { i, d -> user.putDraft(((d as? kotlinx.serialization.json.JsonObject)?.get("savedAt") as? kotlinx.serialization.json.JsonPrimitive)?.content ?: "old$i", "", d.toString(), now - i) }
                }
            }.onSuccess { home.edit(commit = true) { remove("drafts") } }
        }
        settings.getString("videoProgress", null)?.let { t ->
            runCatching {
                user.transaction {
                    json.decodeFromString<Map<String, List<Long>>>(t).entries.forEachIndexed { i, (url, v) -> user.putProgress(url, json.encodeToString(v), now - 1_000_000 + i) }
                }
            }.onSuccess { settings.edit(commit = true) { remove("videoProgress") } }
        }
        // The old 60-post feed files: dropped, feeds refill at once.
        deleteFile(joinPath(cache, "feeds"))
    }
}
