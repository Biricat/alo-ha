package app.marumaru.platform

import android.content.Context
import android.content.SharedPreferences

/** SharedPreferences under the same names as always, so nothing saved is lost. */
internal class Prefs(private val p: SharedPreferences) : KeyValues {
    override fun getString(key: String, default: String?) = p.getString(key, default)
    override fun getInt(key: String, default: Int) = p.getInt(key, default)
    override fun getLong(key: String, default: Long) = p.getLong(key, default)
    override fun getFloat(key: String, default: Float) = p.getFloat(key, default)
    override fun getBoolean(key: String, default: Boolean) = p.getBoolean(key, default)
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? = p.getStringSet(key, default)
    override fun contains(key: String) = p.contains(key)

    override fun edit(commit: Boolean, action: KeyValues.Editor.() -> Unit) {
        val before = if (commit) p.all else null
        val changed = if (commit) mutableSetOf<String>() else null
        fun mark(key: String) = key.also { changed?.add(it) }
        val e = p.edit()
        object : KeyValues.Editor {
            override fun putString(key: String, value: String?) = apply { e.putString(mark(key), value) }
            override fun putInt(key: String, value: Int) = apply { e.putInt(mark(key), value) }
            override fun putLong(key: String, value: Long) = apply { e.putLong(mark(key), value) }
            override fun putFloat(key: String, value: Float) = apply { e.putFloat(mark(key), value) }
            override fun putBoolean(key: String, value: Boolean) = apply { e.putBoolean(mark(key), value) }
            override fun putStringSet(key: String, value: Set<String>?) = apply { e.putStringSet(mark(key), value) }
            override fun remove(key: String) = apply { e.remove(mark(key)) }
            override fun clear() = apply {
                if (before != null) changed?.addAll(before.keys)
                e.clear()
            }
        }.action()
        if (before == null || changed == null) return e.apply()
        try {
            check(e.commit()) { "Couldn’t save preferences" }
        } catch (failure: Exception) {
            // Android changes the in-memory map before writing the file. A retry must not see a
            // failed migration as complete. AccountStore holds its lock across this rollback.
            val restore = p.edit()
            for (key in changed) when (val value = before[key]) {
                null -> restore.remove(key)
                is String -> restore.putString(key, value)
                is Int -> restore.putInt(key, value)
                is Long -> restore.putLong(key, value)
                is Float -> restore.putFloat(key, value)
                is Boolean -> restore.putBoolean(key, value)
                is Set<*> -> restore.putStringSet(key, value.filterIsInstance<String>().toSet())
            }
            if (!restore.commit()) failure.addSuppressed(IllegalStateException("Couldn’t persist preference rollback"))
            throw failure
        }
    }
}

actual fun keyValues(name: String): KeyValues = Prefs(AppContext.context.getSharedPreferences(name, Context.MODE_PRIVATE))
