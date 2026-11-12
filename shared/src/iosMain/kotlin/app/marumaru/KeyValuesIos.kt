package app.marumaru

import platform.Foundation.NSUserDefaults

/** [KeyValues] over NSUserDefaults, one suite per name. */
class IosKeyValues(name: String) : KeyValues {
    private val d = NSUserDefaults(suiteName = "app.marumaru.$name")
    override fun getString(key: String, default: String?) = d.stringForKey(key) ?: default
    override fun getInt(key: String, default: Int) = if (contains(key)) d.integerForKey(key).toInt() else default
    override fun getLong(key: String, default: Long) = if (contains(key)) d.integerForKey(key) else default
    override fun getFloat(key: String, default: Float) = if (contains(key)) d.floatForKey(key) else default
    override fun getBoolean(key: String, default: Boolean) = if (contains(key)) d.boolForKey(key) else default
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? = (d.arrayForKey(key) as? List<String>)?.toSet() ?: default
    override fun contains(key: String) = d.objectForKey(key) != null

    override fun edit(commit: Boolean, action: KeyValues.Editor.() -> Unit) {
        object : KeyValues.Editor {
            override fun putString(key: String, value: String?) = apply { if (value == null) d.removeObjectForKey(key) else d.setObject(value, key) }
            override fun putInt(key: String, value: Int) = apply { d.setInteger(value.toLong(), key) }
            override fun putLong(key: String, value: Long) = apply { d.setInteger(value, key) }
            override fun putFloat(key: String, value: Float) = apply { d.setFloat(value, key) }
            override fun putBoolean(key: String, value: Boolean) = apply { d.setBool(value, key) }
            override fun putStringSet(key: String, value: Set<String>?) = apply { if (value == null) d.removeObjectForKey(key) else d.setObject(value.toList(), key) }
            override fun remove(key: String) = apply { d.removeObjectForKey(key) }
            override fun clear() = apply { d.dictionaryRepresentation().keys.forEach { d.removeObjectForKey(it as String) } }
        }.action()
    }
}
