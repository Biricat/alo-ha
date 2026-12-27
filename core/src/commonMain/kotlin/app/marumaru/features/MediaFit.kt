package app.marumaru.features

import app.marumaru.net.get
import app.marumaru.net.str
import kotlinx.serialization.json.JsonElement
import kotlin.math.sqrt

object MediaFit {
    const val DEFAULT_IMAGE_LIMIT = 950_000

    /** Each unknown destination already contributes the fallback through Limits.imageBytes. */
    fun imageLimit(destinations: List<Int>) = destinations.minOrNull() ?: DEFAULT_IMAGE_LIMIT

    fun tooLarge(bytes: Long?, limit: Long?): Boolean = bytes != null && limit != null && bytes > limit

    /** Negative quotas are unlimited. Check both the daily and lifetime balance. */
    fun videoRoom(profile: JsonElement, used: JsonElement?): Long? {
        fun remaining(name: String, spent: String): Long? {
            val limit = profile[name].str?.toLongOrNull()?.takeIf { it >= 0 } ?: return null
            val already = used[spent].str?.toLongOrNull()?.coerceAtLeast(0) ?: 0L
            return (limit - already).coerceAtLeast(0)
        }
        return listOfNotNull(
            remaining("videoQuota", "videoQuotaUsed"),
            remaining("videoQuotaDaily", "videoQuotaUsedDaily"),
        ).minOrNull()
    }

    /** Scale down only after the current dimensions fail at a usable JPEG quality. */
    fun smallerSide(side: Int, bytes: Int, limit: Int): Int? {
        if (side <= 320 || bytes <= limit || limit <= 0) return null
        val ratio = (sqrt(limit.toDouble() / bytes) * .95).coerceIn(.4, .85)
        return (side * ratio).toInt().coerceAtLeast(320)
    }
}

class MediaTooLarge(message: String) : IllegalStateException(message)
