package app.marumaru

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val clock = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
private val day = DateTimeFormatter.ofPattern("d MMM").withZone(ZoneId.systemDefault())

actual fun clockLabel(epochMs: Long): String = clock.format(Instant.ofEpochMilli(epochMs))
actual fun dayLabel(epochMs: Long): String = day.format(Instant.ofEpochMilli(epochMs))
