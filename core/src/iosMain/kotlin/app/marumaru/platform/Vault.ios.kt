@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.platform

import app.marumaru.config.Brand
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
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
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

/**
 * AES-256 with a random key kept in the Keychain (readable after the first unlock, so background checks work);
 * the sealed text is the IV and ciphertext in Base64, as on Android.
 */
actual object Vault {
    private const val SERVICE = "${Brand.ID}.accounts"
    private const val KEY = "vault-key"

    private fun query(vararg pairs: Pair<Any?, Any?>): CFMutableDictionaryRef? =
        CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr).also { q ->
            CFDictionaryAddValue(q, kSecClass, kSecClassGenericPassword)
            CFDictionaryAddValue(q, kSecAttrService, CFBridgingRetain(SERVICE))
            CFDictionaryAddValue(q, kSecAttrAccount, CFBridgingRetain(KEY))
            pairs.forEach { (k, v) -> CFDictionaryAddValue(q, k as platform.CoreFoundation.CFStringRef?, v as platform.CoreFoundation.CFTypeRef?) }
        }

    private fun read(): String? = memScoped {
        val out = alloc<CFTypeRefVar>()
        if (SecItemCopyMatching(query(kSecReturnData to kCFBooleanTrue, kSecMatchLimit to kSecMatchLimitOne), out.ptr) != errSecSuccess) return null
        val data = CFBridgingRelease(out.value) as? NSData ?: return null
        NSString.create(data, NSUTF8StringEncoding)?.toString()
    }

    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun write(value: String) {
        val data = (value as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val status = SecItemAdd(query(kSecValueData to CFBridgingRetain(data), kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlock), null)
        check(status == errSecSuccess) { "Keychain write failed ($status)" }
    }

    private val key: ByteArray by lazy { read()?.let(::base64Decode) ?: secureRandom(32).also { write(base64Encode(it)) } }

    actual fun seal(plain: String): String {
        val iv = secureRandom(16)
        return base64Encode(iv + aesCbc(true, key, iv, plain.encodeToByteArray()))
    }

    actual fun open(sealed: String): String {
        val raw = base64Decode(sealed)
        return aesCbc(false, key, raw.copyOfRange(0, 16), raw.copyOfRange(16, raw.size)).decodeToString()
    }
}

private val accountLock = platform.Foundation.NSRecursiveLock()
internal actual fun <T> withAccountLock(block: () -> T): T {
    accountLock.lock()
    try { return block() } finally { accountLock.unlock() }
}
