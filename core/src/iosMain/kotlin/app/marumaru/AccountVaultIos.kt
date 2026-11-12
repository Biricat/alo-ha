package app.marumaru

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDefaults
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlock
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData

/** Accounts in the Keychain (readable after the first unlock, so background checks work); the waiting sign-in in settings. */
@OptIn(ExperimentalForeignApi::class)
class IosAccountVault : AccountVault {
    private val service = "app.marumaru.accounts"

    private fun query(account: String, vararg pairs: Pair<Any?, Any?>): CFMutableDictionaryRef? =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr).also { q ->
            CFDictionaryAddValue(q, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(q, kSecAttrService, CFBridgingRetain(service))
            CFDictionaryAddValue(q, kSecAttrAccount, CFBridgingRetain(account))
            pairs.forEach { (k, v) -> CFDictionaryAddValue(q, k as platform.CoreFoundation.CFStringRef?, v as platform.CoreFoundation.CFTypeRef?) }
        }

    private fun read(account: String): String? = memScoped {
        val out = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(query(account, kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne), out.ptr)
        if (status != errSecSuccess) return null
        val data = CFBridgingRelease(out.value) as? NSData ?: return null
        NSString.create(data, NSUTF8StringEncoding)?.toString()
    }

    private fun write(account: String, value: String) {
        SecItemDelete(query(account))
        val data = (value as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val status = SecItemAdd(query(account, kSecValueData to CFBridgingRetain(data), kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlock), null)
        check(status == errSecSuccess) { "Keychain write failed ($status)" }
    }

    override fun readAccounts() = read("accounts")
    override fun writeAccounts(json: String) = write("accounts", json)

    override fun readSecret(name: String) = read("secret.$name")
    override fun writeSecret(name: String, value: String?) { if (value == null) SecItemDelete(query("secret.$name")) else write("secret.$name", value) }

    override var pending: String?
        get() = NSUserDefaults.standardUserDefaults.stringForKey(PENDING)
        set(v) = NSUserDefaults.standardUserDefaults.run { if (v == null) removeObjectForKey(PENDING) else setObject(v, PENDING) }

    private companion object { const val PENDING = "marumaru.pending" }
}
