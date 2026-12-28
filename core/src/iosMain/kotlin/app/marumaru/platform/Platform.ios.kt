@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class, kotlinx.cinterop.BetaInteropApi::class)

package app.marumaru.platform

import platform.Foundation.precomposedStringWithCanonicalMapping
import kotlin.io.encoding.Base64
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
import platform.Security.SecRandomCopyBytes
import platform.Security.kSecRandomDefault
import platform.posix.size_tVar
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSCachesDirectory
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathForDirectoriesInDomains
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.NSUserDomainMask
import platform.Foundation.stringByAppendingPathComponent
import platform.Foundation.stringWithContentsOfFile
import platform.Foundation.writeToFile
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.Foundation.stringByRemovingPercentEncoding
import platform.Foundation.NSLocale
import platform.Foundation.currentLocale
import platform.Foundation.languageCode
import platform.Foundation.localizedStringForLanguageCode
import platform.Foundation.NSNumber
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSProcessInfoThermalState
import platform.Foundation.lowPowerModeEnabled
import platform.Foundation.thermalState
import platform.Foundation.NSNumberFormatter
import platform.Foundation.timeIntervalSince1970
import kotlin.time.Instant

internal actual val isIos = true
internal actual fun handlesVerifiedLink(url: String) = false

private val rfc1123 = NSDateFormatter().apply {
    locale = NSLocale(localeIdentifier = "en_US_POSIX")
    dateFormat = "EEE, dd MMM yyyy HH:mm:ss zzz"
}

actual fun parseHttpDate(s: String): Instant? =
    rfc1123.dateFromString(s)?.let { Instant.fromEpochMilliseconds((it.timeIntervalSince1970 * 1000).toLong()) }

private val decimal = NSNumberFormatter().apply { minimumFractionDigits = 1u; maximumFractionDigits = 1u; minimumIntegerDigits = 1u }

actual fun oneDecimal(x: Float): String = decimal.stringFromNumber(NSNumber(float = x)) ?: x.toString()

private val integers = NSNumberFormatter().apply {
    numberStyle = platform.Foundation.NSNumberFormatterDecimalStyle
    maximumFractionDigits = 0u
    usesGroupingSeparator = true
}

actual fun localizedInteger(value: Int): String = integers.stringFromNumber(NSNumber(int = value)) ?: value.toString()


actual fun base64Encode(b: ByteArray): String = Base64.Default.encode(b)

/** Under 4 GB: iPhone XR, SE and older. */
actual fun isSlowPhone(): Boolean = NSProcessInfo.processInfo.physicalMemory < 3_700_000_000uL

actual fun savingPower(): Boolean = NSProcessInfo.processInfo.let {
    it.lowPowerModeEnabled || it.thermalState >= NSProcessInfoThermalState.NSProcessInfoThermalStateSerious
}

actual fun deviceAbis(): List<String> = emptyList()

actual fun base64Decode(s: String): ByteArray = Base64.Mime.decode(s)

/** Characters URLEncoder leaves alone. */
private fun plain(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '.' || c == '-' || c == '*' || c == '_'

actual fun urlEncode(s: String): String = buildString {
    for (b in s.encodeToByteArray()) {
        val c = (b.toInt() and 0xFF).toChar()
        when {
            c == ' ' -> append('+')
            b >= 0 && plain(c) -> append(c)
            else -> append('%').append("0123456789ABCDEF"[(b.toInt() shr 4) and 0xF]).append("0123456789ABCDEF"[b.toInt() and 0xF])
        }
    }
}

@Suppress("CAST_NEVER_SUCCEEDS")
actual fun urlDecode(s: String): String = (s.replace('+', ' ') as NSString).stringByRemovingPercentEncoding() ?: s

actual fun urlHost(url: String): String? = NSURLComponents.componentsWithString(url)?.host

actual fun urlResolve(base: String, href: String): String? =
    NSURL(string = base)?.let { NSURL(string = href, relativeToURL = it) }?.absoluteString

actual fun parseUrl(s: String): Url? = NSURLComponents.componentsWithString(s)?.let { u ->
    Url(u.host, u.percentEncodedPath.orEmpty()) { name ->
        u.queryItems?.firstOrNull { (it as NSURLQueryItem).name == name }?.let { (it as NSURLQueryItem).value }
    }
}

actual fun htmlToText(s: String, compact: Boolean): String = app.marumaru.text.htmlText(s)

actual fun deviceLanguage(): String = NSLocale.currentLocale.languageCode

actual fun languageName(code: String): String = NSLocale.currentLocale.localizedStringForLanguageCode(code).orEmpty()

actual fun scriptCounts(text: String): Map<String, Int> {
    val counts = HashMap<String, Int>()
    var i = 0
    while (i < text.length) {
        val c = text[i]
        val cp = if (c.isHighSurrogate() && i + 1 < text.length) ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00) + 0x10000 else c.code
        i += if (cp > 0xFFFF) 2 else 1
        if (cp <= 0xFFFF && !cp.toChar().isLetter() && cp !in 0x3040..0x30FF) continue
        val script = when (cp) {
            in 0x3040..0x309F -> "hiragana"; in 0x30A0..0x30FF, in 0x31F0..0x31FF -> "katakana"
            in 0xAC00..0xD7AF, in 0x1100..0x11FF, in 0x3130..0x318F -> "hangul"
            in 0x4E00..0x9FFF, in 0x3400..0x4DBF, in 0x20000..0x2FA1F, in 0xF900..0xFAFF -> "han"
            in 0x0E00..0x0E7F -> "thai"; in 0x0600..0x06FF, in 0x0750..0x077F, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> "arabic"
            in 0x0590..0x05FF -> "hebrew"; in 0x0370..0x03FF, in 0x1F00..0x1FFF -> "greek"
            in 0x0900..0x097F -> "devanagari"; in 0x0400..0x04FF, in 0x0500..0x052F -> "cyrillic"
            else -> "other"
        }
        counts[script] = (counts[script] ?: 0) + 1
    }
    return counts
}

actual fun secureRandom(n: Int): ByteArray = ByteArray(n).also { b ->
    if (n > 0) b.usePinned { check(SecRandomCopyBytes(kSecRandomDefault, n.toULong(), it.addressOf(0)) == 0) }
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

/** Application Support, made on first use (iOS doesn't create it). */
private val files: String by lazy {
    (NSSearchPathForDirectoriesInDomains(NSApplicationSupportDirectory, NSUserDomainMask, true).first() as String)
        .also { NSFileManager.defaultManager.createDirectoryAtPath(it, true, null, null) }
}

actual fun filesDir(): String = files

@Suppress("CAST_NEVER_SUCCEEDS")
actual fun joinPath(dir: String, name: String): String = (dir as NSString).stringByAppendingPathComponent(name)

actual fun readFileText(path: String): String =
    NSString.stringWithContentsOfFile(path, NSUTF8StringEncoding, null) ?: throw IllegalStateException("Can't read $path")

@Suppress("CAST_NEVER_SUCCEEDS")
actual fun writeFileText(path: String, text: String) {
    check((text as NSString).writeToFile(path, true, NSUTF8StringEncoding, null)) { "Can't write $path" }
}

// shortcut: not interrupted on iOS, the blocking call finishes in the background; fine while calls have timeouts.
actual suspend fun <T> interruptible(context: kotlin.coroutines.CoroutineContext, block: () -> T): T = kotlinx.coroutines.withContext(context) { block() }

actual fun graphemeCount(text: String): Int = app.marumaru.text.graphemeCountKotlin(text)

actual fun cacheDir(): String = NSSearchPathForDirectoriesInDomains(NSCachesDirectory, NSUserDomainMask, true).first() as String

actual fun makeDirs(path: String) { NSFileManager.defaultManager.createDirectoryAtPath(path, true, null, null) }

@Suppress("CAST_NEVER_SUCCEEDS")
actual fun composed(s: String): String = (s as platform.Foundation.NSString).precomposedStringWithCanonicalMapping
