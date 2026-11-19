package app.marumaru.platform

import kotlin.io.encoding.Base64
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSString
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.Foundation.stringByRemovingPercentEncoding
import platform.Foundation.NSLocale
import platform.Foundation.NSNumber
import platform.Foundation.NSNumberFormatter
import platform.Foundation.timeIntervalSince1970
import kotlin.time.Instant

private val rfc1123 = NSDateFormatter().apply {
    locale = NSLocale(localeIdentifier = "en_US_POSIX")
    dateFormat = "EEE, dd MMM yyyy HH:mm:ss zzz"
}

actual fun parseHttpDate(s: String): Instant? =
    rfc1123.dateFromString(s)?.let { Instant.fromEpochMilliseconds((it.timeIntervalSince1970 * 1000).toLong()) }

private val decimal = NSNumberFormatter().apply { minimumFractionDigits = 1u; maximumFractionDigits = 1u; minimumIntegerDigits = 1u }

actual fun oneDecimal(x: Float): String = decimal.stringFromNumber(NSNumber(float = x)) ?: x.toString()

actual fun base64Encode(b: ByteArray): String = Base64.Default.encode(b)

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
