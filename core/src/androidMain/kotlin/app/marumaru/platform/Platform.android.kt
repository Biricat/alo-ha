package app.marumaru.platform

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

actual fun parseHttpDate(s: String): Instant? =
    runCatching { ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toKotlinInstant() }.getOrNull()

actual fun oneDecimal(x: Float): String = "%.1f".format(x)
