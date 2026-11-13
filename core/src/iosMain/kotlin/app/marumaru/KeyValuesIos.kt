package app.marumaru

import platform.Foundation.NSUserDefaults

/** The app group the app and its notification extension share (settings, and the keychain group for accounts). */
const val APP_GROUP = "group.app.marumaru"

/**
 * [KeyValues] over NSUserDefaults in the app group, so the notification extension reads the same settings; [name]
 * prefixes the keys. Values from the old one-suite-per-name layout are copied over once.
 */
class IosKeyValues(name: String) : KeyValues {
    private val shared = NSUserDefaults(suiteName = APP_GROUP)
    private val prefix = "$name/"
    private val d = Prefixed(shared, prefix)

    init {
        val moved = prefix + "_moved"
        if (!shared.boolForKey(moved)) {
            NSUserDefaults.standardUserDefaults.persistentDomainForName("app.marumaru.$name")?.forEach { (k, v) -> shared.setObject(v, prefix + k) }
            shared.setBool(true, moved)
        }
    }

    /** One name's keys inside the shared suite. */
    private class Prefixed(val d: NSUserDefaults, val p: String) {
        fun stringForKey(k: String) = d.stringForKey(p + k)
        fun integerForKey(k: String) = d.integerForKey(p + k)
        fun floatForKey(k: String) = d.floatForKey(p + k)
        fun boolForKey(k: String) = d.boolForKey(p + k)
        fun arrayForKey(k: String) = d.arrayForKey(p + k)
        fun objectForKey(k: String) = d.objectForKey(p + k)
        fun removeObjectForKey(k: String) = d.removeObjectForKey(p + k)
        fun setObject(v: Any?, k: String) = d.setObject(v, p + k)
        fun setInteger(v: Long, k: String) = d.setInteger(v, p + k)
        fun setFloat(v: Float, k: String) = d.setFloat(v, p + k)
        fun setBool(v: Boolean, k: String) = d.setBool(v, p + k)
        fun keys() = d.dictionaryRepresentation().keys.mapNotNull { (it as? String)?.takeIf { k -> k.startsWith(p) }?.removePrefix(p) }
    }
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
            override fun clear() = apply { d.keys().forEach { d.removeObjectForKey(it) } }
        }.action()
    }
}
