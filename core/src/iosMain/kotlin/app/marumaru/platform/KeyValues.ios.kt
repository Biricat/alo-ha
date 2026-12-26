package app.marumaru.platform

import platform.Foundation.NSUserDefaults

/** NSUserDefaults; [name] prefixes the keys, so each name is its own set as on Android. */
private class Defaults(name: String) : KeyValues {
    private val d = NSUserDefaults.standardUserDefaults
    private val p = "$name/"

    override fun getString(key: String, default: String?) = d.stringForKey(p + key) ?: default
    override fun getInt(key: String, default: Int) = if (contains(key)) d.integerForKey(p + key).toInt() else default
    override fun getLong(key: String, default: Long) = if (contains(key)) d.integerForKey(p + key) else default
    override fun getFloat(key: String, default: Float) = if (contains(key)) d.floatForKey(p + key) else default
    override fun getBoolean(key: String, default: Boolean) = if (contains(key)) d.boolForKey(p + key) else default
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? = (d.arrayForKey(p + key) as? List<String>)?.toSet() ?: default
    override fun contains(key: String) = d.objectForKey(p + key) != null

    override fun edit(commit: Boolean, action: KeyValues.Editor.() -> Unit) {
        object : KeyValues.Editor {
            override fun putString(key: String, value: String?) = apply { if (value == null) d.removeObjectForKey(p + key) else d.setObject(value, p + key) }
            override fun putInt(key: String, value: Int) = apply { d.setInteger(value.toLong(), p + key) }
            override fun putLong(key: String, value: Long) = apply { d.setInteger(value, p + key) }
            override fun putFloat(key: String, value: Float) = apply { d.setFloat(value, p + key) }
            override fun putBoolean(key: String, value: Boolean) = apply { d.setBool(value, p + key) }
            override fun putStringSet(key: String, value: Set<String>?) = apply { if (value == null) d.removeObjectForKey(p + key) else d.setObject(value.toList(), p + key) }
            override fun remove(key: String) = apply { d.removeObjectForKey(p + key) }
            override fun clear() = apply {
                d.dictionaryRepresentation().keys.mapNotNull { (it as? String)?.takeIf { k -> k.startsWith(p) } }.forEach { d.removeObjectForKey(it) }
            }
        }.action()
    }
}

actual fun keyValues(name: String): KeyValues = Defaults(name)
