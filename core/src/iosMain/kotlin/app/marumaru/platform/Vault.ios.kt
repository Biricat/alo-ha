@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.platform

import app.marumaru.config.Brand
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCHmac
import platform.CoreCrypto.kCCHmacAlgSHA256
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
import platform.Security.SecItemUpdate
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.timingsafe_bcmp

/** CommonCrypto encrypt-then-MAC. The two independent keys are available to background checks after unlock. */
actual object Vault {
    private const val SERVICE = "${Brand.ID}.accounts"
    private const val KEY = "vault-v2"
    private const val LEGACY = "vault-key"

    private inline fun <T> dictionary(account: String?, block: (CFMutableDictionaryRef) -> T): T {
        val query = checkNotNull(CFDictionaryCreateMutable(null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr))
        try {
            if (account != null) {
                CFDictionaryAddValue(query, kSecClass, kSecClassGenericPassword)
                val service = CFBridgingRetain(SERVICE)
                val name = CFBridgingRetain(account)
                CFDictionaryAddValue(query, kSecAttrService, service)
                CFDictionaryAddValue(query, kSecAttrAccount, name)
                CFBridgingRelease(service)
                CFBridgingRelease(name)
            }
            return block(query)
        } finally {
            CFBridgingRelease(query)
        }
    }

    private fun read(account: String): ByteArray? = memScoped {
        val out = alloc<CFTypeRefVar>()
        val status = dictionary(account) { query ->
            CFDictionaryAddValue(query, kSecReturnData, kCFBooleanTrue)
            CFDictionaryAddValue(query, kSecMatchLimit, kSecMatchLimitOne)
            SecItemCopyMatching(query, out.ptr)
        }
        if (status == errSecItemNotFound) return@memScoped null
        check(status == errSecSuccess) { "Keychain read failed ($status)" }
        val data = CFBridgingRelease(out.value) as NSData
        base64Decode(checkNotNull(NSString.create(data, NSUTF8StringEncoding)).toString())
    }

    @Suppress("CAST_NEVER_SUCCEEDS")
    private fun generate(): ByteArray {
        val bytes = secureRandom(64)
        val data = checkNotNull((base64Encode(bytes) as NSString).dataUsingEncoding(NSUTF8StringEncoding))
        val status = dictionary(KEY) { query ->
            val value = CFBridgingRetain(data)
            CFDictionaryAddValue(query, kSecValueData, value)
            CFBridgingRelease(value)
            CFDictionaryAddValue(query, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            SecItemAdd(query, null)
        }
        check(status == errSecSuccess) { "Keychain write failed ($status)" }
        return bytes
    }

    private var keys: ByteArray? = null
    private fun keys(create: Boolean) = withAccountLock {
        keys ?: checkNotNull(read(KEY) ?: if (create) generate() else null).also {
            check(it.size == 64)
            keys = it
        }
    }

    private fun mac(keys: ByteArray, purpose: VaultPurpose, body: ByteArray): ByteArray {
        val input = purpose.context.encodeToByteArray() + body
        val tag = ByteArray(32)
        keys.usePinned { k -> input.usePinned { b -> tag.usePinned { t ->
            CCHmac(kCCHmacAlgSHA256, k.addressOf(32), 32uL, b.addressOf(0), input.size.toULong(), t.addressOf(0))
        } } }
        return tag
    }

    actual fun seal(plain: String, purpose: VaultPurpose): String {
        val keys = keys(create = true)
        val iv = secureRandom(16)
        val body = iv + aesCbc(true, keys.copyOf(32), iv, plain.encodeToByteArray())
        return base64Encode(body + mac(keys, purpose, body))
    }

    actual fun open(sealed: String, purpose: VaultPurpose): String {
        val keys = keys(create = false)
        val raw = base64Decode(sealed)
        require(raw.size >= 64 && raw.size % 16 == 0)
        val body = raw.copyOf(raw.size - 32)
        val expected = mac(keys, purpose, body)
        expected.usePinned { tag -> raw.usePinned { input ->
            check(timingsafe_bcmp(tag.addressOf(0), input.addressOf(body.size), 32uL) == 0)
        } }
        return decrypt(keys.copyOf(32), body)
    }

    internal actual fun openLegacyAccounts(sealed: String): String {
        val old = checkNotNull(read(LEGACY))
        check(old.size == 32)
        // Keep the old key readable only here until the new preference has reached disk.
        val status = dictionary(LEGACY) { query ->
            dictionary(null) { attrs ->
                CFDictionaryAddValue(attrs, kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
                SecItemUpdate(query, attrs)
            }
        }
        check(status == errSecSuccess) { "Keychain update failed ($status)" }
        return decrypt(old, base64Decode(sealed))
    }

    private fun decrypt(key: ByteArray, body: ByteArray): String {
        require(body.size >= 32 && body.size % 16 == 0)
        return aesCbc(false, key, body.copyOf(16), body.copyOfRange(16, body.size)).decodeToString(throwOnInvalidSequence = true)
    }
}

private val accountLock = platform.Foundation.NSRecursiveLock()
internal actual fun <T> withAccountLock(block: () -> T): T {
    accountLock.lock()
    try { return block() } finally { accountLock.unlock() }
}
