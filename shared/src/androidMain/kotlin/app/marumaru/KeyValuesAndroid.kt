package app.marumaru

import android.content.SharedPreferences

/** [KeyValues] over Android's SharedPreferences. */
class AndroidKeyValues(private val p: SharedPreferences) : KeyValues {
    override fun getString(key: String, default: String?) = p.getString(key, default)
    override fun getInt(key: String, default: Int) = p.getInt(key, default)
    override fun getLong(key: String, default: Long) = p.getLong(key, default)
    override fun getFloat(key: String, default: Float) = p.getFloat(key, default)
    override fun getBoolean(key: String, default: Boolean) = p.getBoolean(key, default)
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? = p.getStringSet(key, default)
    override fun contains(key: String) = p.contains(key)

    override fun edit(commit: Boolean, action: KeyValues.Editor.() -> Unit) {
        val e = p.edit()
        object : KeyValues.Editor {
            override fun putString(key: String, value: String?) = apply { e.putString(key, value) }
            override fun putInt(key: String, value: Int) = apply { e.putInt(key, value) }
            override fun putLong(key: String, value: Long) = apply { e.putLong(key, value) }
            override fun putFloat(key: String, value: Float) = apply { e.putFloat(key, value) }
            override fun putBoolean(key: String, value: Boolean) = apply { e.putBoolean(key, value) }
            override fun putStringSet(key: String, value: Set<String>?) = apply { e.putStringSet(key, value) }
            override fun remove(key: String) = apply { e.remove(key) }
            override fun clear() = apply { e.clear() }
        }.action()
        if (commit) e.commit() else e.apply()
    }
}
