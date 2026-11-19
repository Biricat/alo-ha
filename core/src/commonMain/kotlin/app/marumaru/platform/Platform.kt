package app.marumaru.platform

import kotlin.time.Instant

/** What differs between Android and iOS, kept to the few calls the shared code makes. */

/** Wall-clock milliseconds (System.currentTimeMillis()). */
fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/** An RFC 1123 date as RSS sends it ("Tue, 10 Jun 2025 04:00:00 GMT"), or null. */
expect fun parseHttpDate(s: String): Instant?

/** [x] with one decimal in the phone's number format ("%.1f"). */
expect fun oneDecimal(x: Float): String
