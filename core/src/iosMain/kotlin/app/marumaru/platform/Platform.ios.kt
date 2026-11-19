package app.marumaru.platform

import platform.Foundation.NSDateFormatter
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
