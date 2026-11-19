package app.marumaru.text

import app.marumaru.platform.oneDecimal

fun compact(n: Int): String = when {
    n >= 1_000_000 -> oneDecimal(n / 1_000_000f) + "M"
    n >= 10_000 -> "${n / 1000}K"
    n >= 1_000 -> oneDecimal(n / 1000f) + "K"
    else -> n.toString()
}
