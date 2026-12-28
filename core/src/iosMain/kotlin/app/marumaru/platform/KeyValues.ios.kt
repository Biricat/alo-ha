@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.platform

import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.*

/** NSUserDefaults doesn't report write failures. Keep new encrypted records out of backups
 * because their Keychain key is device-only. AccountStore removes legacy defaults only
 * after the atomic write succeeds. */
private object AccountFiles {
    val records = setOf("sealedV2", "pendingV2")
    private val directory get() = joinPath(filesDir(), "account-vault")
    private val protection = mapOf<Any?, Any?>(
        NSFileProtectionKey to NSFileProtectionCompleteUntilFirstUserAuthentication,
    )

    fun read(key: String): String? = memScoped {
        val failure = alloc<ObjCObjectVar<NSError?>>()
        val text = NSString.stringWithContentsOfFile(joinPath(directory, key), NSUTF8StringEncoding, failure.ptr)
        if (text == null) {
            val reason = failure.value
            check(reason != null && reason.domain == NSCocoaErrorDomain && reason.code == NSFileReadNoSuchFileError)
        }
        text
    }

    fun write(key: String, value: String?) {
        val manager = NSFileManager.defaultManager
        val path = joinPath(directory, key)
        if (value == null) {
            if (read(key) != null) check(manager.removeItemAtPath(path, null))
            return
        }
        check(manager.createDirectoryAtPath(directory, true, protection, null))
        val folder = NSURL.fileURLWithPath(directory)
        check(folder.setResourceValue(NSNumber.numberWithBool(true), NSURLIsExcludedFromBackupKey, null))
        writeFileText(path, value)
    }
}

/** NSUserDefaults; [name] prefixes the keys, so each name is its own set as on Android. */
private class Defaults(name: String) : KeyValues {
    private val d = NSUserDefaults.standardUserDefaults
    private val p = "$name/"

    private fun isAccountFile(key: String) = p == "accounts/" && key in AccountFiles.records
    override fun getString(key: String, default: String?) =
        (if (isAccountFile(key)) AccountFiles.read(key) else d.stringForKey(p + key)) ?: default
    override fun getInt(key: String, default: Int) = if (contains(key)) d.integerForKey(p + key).toInt() else default
    override fun getLong(key: String, default: Long) = if (contains(key)) d.integerForKey(p + key) else default
    override fun getFloat(key: String, default: Float) = if (contains(key)) d.floatForKey(p + key) else default
    override fun getBoolean(key: String, default: Boolean) = if (contains(key)) d.boolForKey(p + key) else default
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, default: Set<String>?): Set<String>? = (d.arrayForKey(p + key) as? List<String>)?.toSet() ?: default
    override fun contains(key: String) =
        if (isAccountFile(key)) AccountFiles.read(key) != null else d.objectForKey(p + key) != null

    override fun edit(commit: Boolean, action: KeyValues.Editor.() -> Unit) {
        object : KeyValues.Editor {
            override fun putString(key: String, value: String?) = apply {
                when {
                    isAccountFile(key) -> AccountFiles.write(key, value)
                    value == null -> d.removeObjectForKey(p + key)
                    else -> d.setObject(value, p + key)
                }
            }
            override fun putInt(key: String, value: Int) = apply { d.setInteger(value.toLong(), p + key) }
            override fun putLong(key: String, value: Long) = apply { d.setInteger(value, p + key) }
            override fun putFloat(key: String, value: Float) = apply { d.setFloat(value, p + key) }
            override fun putBoolean(key: String, value: Boolean) = apply { d.setBool(value, p + key) }
            override fun putStringSet(key: String, value: Set<String>?) = apply { if (value == null) d.removeObjectForKey(p + key) else d.setObject(value.toList(), p + key) }
            override fun remove(key: String) = putString(key, null)
            override fun clear() = apply {
                if (p == "accounts/") AccountFiles.records.forEach { AccountFiles.write(it, null) }
                d.dictionaryRepresentation().keys.mapNotNull { (it as? String)?.takeIf { k -> k.startsWith(p) } }.forEach { d.removeObjectForKey(it) }
            }
        }.action()
    }
}

actual fun keyValues(name: String): KeyValues = Defaults(name)
