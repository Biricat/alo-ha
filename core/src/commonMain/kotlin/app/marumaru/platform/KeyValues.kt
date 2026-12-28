package app.marumaru.platform

/**
 * Small saved settings, by name ("home", "settings"): SharedPreferences on Android (the same files as always, so
 * nothing saved is lost), NSUserDefaults on iOS. Same method names as SharedPreferences.
 */
interface KeyValues {
    fun getString(key: String, default: String?): String?
    fun getInt(key: String, default: Int): Int
    fun getLong(key: String, default: Long): Long
    fun getFloat(key: String, default: Float): Float
    fun getBoolean(key: String, default: Boolean): Boolean
    fun getStringSet(key: String, default: Set<String>?): Set<String>?
    fun contains(key: String): Boolean

    /** [commit] checks the Android disk write. On iOS the encrypted account records always use
     * checked atomic writes, while the OS schedules ordinary NSUserDefaults writes. */
    fun edit(commit: Boolean = false, action: Editor.() -> Unit)

    interface Editor {
        fun putString(key: String, value: String?): Editor
        fun putInt(key: String, value: Int): Editor
        fun putLong(key: String, value: Long): Editor
        fun putFloat(key: String, value: Float): Editor
        fun putBoolean(key: String, value: Boolean): Editor
        fun putStringSet(key: String, value: Set<String>?): Editor
        fun remove(key: String): Editor
        fun clear(): Editor
    }
}

/** The settings saved under [name]. */
expect fun keyValues(name: String): KeyValues
