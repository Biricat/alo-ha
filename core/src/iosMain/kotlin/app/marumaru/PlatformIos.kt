@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreCrypto.CCCrypt
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.CoreCrypto.kCCAlgorithmAES
import platform.CoreCrypto.kCCDecrypt
import platform.CoreCrypto.kCCEncrypt
import platform.CoreCrypto.kCCOptionPKCS7Padding
import platform.CoreCrypto.kCCSuccess
import platform.Foundation.NSFileManager
import platform.Foundation.NSLocale
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.currentLocale
import platform.Foundation.languageCode
import platform.Foundation.localizedStringForLanguageCode
import platform.Foundation.stringByAppendingPathComponent
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.posix.size_tVar

actual class Lock {
    private val l = platform.Foundation.NSRecursiveLock()
    actual fun lock() = l.lock()
    actual fun unlock() = l.unlock()
}


actual fun deviceLanguage(): String = NSLocale.currentLocale.languageCode
actual fun languageName(code: String): String = NSLocale.currentLocale.localizedStringForLanguageCode(code) ?: code

actual fun readFileText(path: String): String? = NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null)
actual fun writeFileText(path: String, text: String) {
    val dir = path.substringBeforeLast('/')
    NSFileManager.defaultManager.createDirectoryAtPath(dir, true, null, null)
    @Suppress("CAST_NEVER_SUCCEEDS")
    (text as NSString).writeToFile(path, true, NSUTF8StringEncoding, null)
}
@Suppress("CAST_NEVER_SUCCEEDS")
actual fun joinPath(dir: String, name: String): String = (dir as NSString).stringByAppendingPathComponent(name)

actual fun secureRandom(n: Int): ByteArray = ByteArray(n).also { b ->
    b.usePinned { SecRandomCopyBytes(kSecRandomDefault, n.toULong(), it.addressOf(0)) }
}

actual fun sha256(b: ByteArray): ByteArray {
    val out = UByteArray(CC_SHA256_DIGEST_LENGTH)
    b.usePinned { input -> out.usePinned { o -> CC_SHA256(if (b.isEmpty()) null else input.addressOf(0), b.size.toUInt(), o.addressOf(0)) } }
    return out.toByteArray()
}

actual fun aesCbc(encrypt: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray = memScoped {
    val out = ByteArray(data.size + 16)
    val moved = alloc<size_tVar>()
    val status = key.usePinned { k -> iv.usePinned { v -> data.usePinned { d -> out.usePinned { o ->
        CCCrypt(if (encrypt) kCCEncrypt else kCCDecrypt, kCCAlgorithmAES, kCCOptionPKCS7Padding, k.addressOf(0), key.size.toULong(), v.addressOf(0),
            if (data.isEmpty()) null else d.addressOf(0), data.size.toULong(), o.addressOf(0), out.size.toULong(), moved.ptr)
    } } } }
    if (status != kCCSuccess) error("Couldn't ${if (encrypt) "encrypt" else "decrypt"} the message.")
    out.copyOf(moved.value.toInt())
}

actual fun keyValues(name: String): KeyValues = IosKeyValues(name)

actual fun filesDir(): String =
    (platform.Foundation.NSSearchPathForDirectoriesInDomains(platform.Foundation.NSApplicationSupportDirectory, platform.Foundation.NSUserDomainMask, true).first() as String)

actual fun cacheDir(): String =
    (platform.Foundation.NSSearchPathForDirectoriesInDomains(platform.Foundation.NSCachesDirectory, platform.Foundation.NSUserDomainMask, true).first() as String)

actual fun deleteFile(path: String) { platform.Foundation.NSFileManager.defaultManager.removeItemAtPath(path, null) }

actual fun fileExists(path: String) = platform.Foundation.NSFileManager.defaultManager.fileExistsAtPath(path)

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun renameFile(from: String, to: String): Boolean = platform.Foundation.NSFileManager.defaultManager.moveItemAtPath(from, to, null)

@OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)
actual fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
    val out = ByteArray(32)
    // Pinned with a spare byte so empty arrays still have an address.
    (key + 0).usePinned { k -> (data + 0).usePinned { d -> out.usePinned { o ->
        platform.CoreCrypto.CCHmac(platform.CoreCrypto.kCCHmacAlgSHA256, k.addressOf(0), key.size.toULong(), d.addressOf(0), data.size.toULong(), o.addressOf(0))
    } } }
    return out
}
