package app.marumaru.i18n

/** Integer cardinal rules for translated counts. An inherited message uses its own language's rules. */
internal fun cardinal(language: String, quantity: Int): String {
    val n = kotlin.math.abs(quantity.toLong())
    val last = (n % 10).toInt()
    val pair = (n % 100).toInt()
    return when (language) {
        "ar" -> when {
            n == 0L -> "zero"
            n == 1L -> "one"
            n == 2L -> "two"
            pair in 3..10 -> "few"
            pair in 11..99 -> "many"
            else -> "other"
        }
        "pl" -> when {
            n == 1L -> "one"
            last in 2..4 && pair !in 12..14 -> "few"
            else -> "many"
        }
        "ru", "uk", "be" -> when {
            last == 1 && pair != 11 -> "one"
            last in 2..4 && pair !in 12..14 -> "few"
            else -> "many"
        }
        "cs", "sk" -> when (n) {
            1L -> "one"
            in 2L..4L -> "few"
            else -> "other"
        }
        "ko", "ja", "zh", "th", "vi", "id", "ms" -> "other"
        "fr", "pt" -> if (n <= 1L) "one" else if (n % 1_000_000 == 0L) "many" else "other"
        "es", "it", "pt-PT" -> if (n == 1L) "one" else if (n != 0L && n % 1_000_000 == 0L) "many" else "other"
        else -> if (n == 1L) "one" else "other"
    }
}
