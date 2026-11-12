package app.marumaru

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.floatOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull

private val os = System.getProperty("os.name").lowercase()
private val home = System.getProperty("user.home")

/** The OS's app-data folder: Application Support on macOS, %APPDATA% on Windows, XDG data on Linux. */
actual fun filesDir(): String = when {
    "mac" in os -> "$home/Library/Application Support/MaruMaru"
    "win" in os -> (System.getenv("APPDATA") ?: "$home/AppData/Roaming") + "\\MaruMaru"
    else -> (System.getenv("XDG_DATA_HOME") ?: "$home/.local/share") + "/marumaru"
}.also { java.io.File(it).mkdirs() }

/** The OS's cache folder: Caches on macOS, %LOCALAPPDATA% on Windows, XDG cache on Linux. */
actual fun cacheDir(): String = when {
    "mac" in os -> "$home/Library/Caches/MaruMaru"
    "win" in os -> (System.getenv("LOCALAPPDATA") ?: "$home/AppData/Local") + "\\MaruMaru\\cache"
    else -> (System.getenv("XDG_CACHE_HOME") ?: "$home/.cache") + "/marumaru"
}.also { java.io.File(it).mkdirs() }

private val stores = SafeMap<String, KeyValues>()

actual fun keyValues(name: String): KeyValues = stores.getOrPut(name) { JsonFileKeyValues(joinPath(filesDir(), "settings-$name.json")) }

/** Settings in one JSON file per name, rewritten on every change (they're small). */
class JsonFileKeyValues(private val path: String) : KeyValues {
    private val lock = Lock()
    private val m: MutableMap<String, JsonElement> =
        runCatching { (json.parseToJsonElement(readFileText(path)!!) as JsonObject).toMutableMap() }.getOrDefault(mutableMapOf())

    private fun prim(key: String) = lock.withLock { m[key] as? JsonPrimitive }
    override fun getString(key: String, default: String?) = prim(key)?.takeIf { it.isString }?.content ?: default
    override fun getInt(key: String, default: Int) = prim(key)?.intOrNull ?: default
    override fun getLong(key: String, default: Long) = prim(key)?.longOrNull ?: default
    override fun getFloat(key: String, default: Float) = prim(key)?.floatOrNull ?: default
    override fun getBoolean(key: String, default: Boolean) = prim(key)?.booleanOrNull ?: default
    override fun getStringSet(key: String, default: Set<String>?) =
        lock.withLock { (m[key] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.content }?.toSet() } ?: default
    override fun contains(key: String) = lock.withLock { key in m }

    override fun edit(commit: Boolean, action: KeyValues.Editor.() -> Unit) {
        val snapshot = lock.withLock {
            object : KeyValues.Editor {
                fun put(k: String, v: JsonElement?) = apply { if (v == null) m.remove(k) else m[k] = v }
                override fun putString(key: String, value: String?) = put(key, value?.let(::JsonPrimitive))
                override fun putInt(key: String, value: Int) = put(key, JsonPrimitive(value))
                override fun putLong(key: String, value: Long) = put(key, JsonPrimitive(value))
                override fun putFloat(key: String, value: Float) = put(key, JsonPrimitive(value))
                override fun putBoolean(key: String, value: Boolean) = put(key, JsonPrimitive(value))
                override fun putStringSet(key: String, value: Set<String>?) = put(key, value?.let { s -> JsonArray(s.map(::JsonPrimitive)) })
                override fun remove(key: String) = apply { m.remove(key) }
                override fun clear() = apply { m.clear() }
            }.action()
            JsonObject(m.toMap()).toString()
        }
        writeFileText(path, snapshot)
    }
}
