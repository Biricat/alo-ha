package app.marumaru

import app.cash.sqldelight.db.SqlDriver

/** Empty in-memory user and cache databases. */
expect fun memoryDrivers(): Pair<SqlDriver, SqlDriver>

/** A fresh empty folder for test files. */
expect fun tempFolder(): String

/** Settings kept in memory. */
class MemoryKeyValues : KeyValues {
    val m = HashMap<String, Any?>()
    override fun getString(key: String, default: String?) = m[key] as? String ?: default
    override fun getInt(key: String, default: Int) = m[key] as? Int ?: default
    override fun getLong(key: String, default: Long) = m[key] as? Long ?: default
    override fun getFloat(key: String, default: Float) = m[key] as? Float ?: default
    override fun getBoolean(key: String, default: Boolean) = m[key] as? Boolean ?: default
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, default: Set<String>?) = m[key] as? Set<String> ?: default
    override fun contains(key: String) = key in m
    override fun edit(commit: Boolean, action: KeyValues.Editor.() -> Unit) {
        object : KeyValues.Editor {
            override fun putString(key: String, value: String?) = apply { m[key] = value }
            override fun putInt(key: String, value: Int) = apply { m[key] = value }
            override fun putLong(key: String, value: Long) = apply { m[key] = value }
            override fun putFloat(key: String, value: Float) = apply { m[key] = value }
            override fun putBoolean(key: String, value: Boolean) = apply { m[key] = value }
            override fun putStringSet(key: String, value: Set<String>?) = apply { m[key] = value }
            override fun remove(key: String) = apply { m.remove(key) }
            override fun clear() = apply { m.clear() }
        }.action()
    }
}
