package app.marumaru.platform

import kotlin.time.Instant

/** What differs between Android and iOS, kept to the few calls the shared code makes. */

internal expect val isIos: Boolean

/** True only when the OS verified this site and will open the link in this installation. */
internal expect fun handlesVerifiedLink(url: String): Boolean

/** Wall-clock milliseconds (System.currentTimeMillis()). */
fun nowMillis(): Long = kotlin.time.Clock.System.now().toEpochMilliseconds()

/** An RFC 1123 date as RSS sends it ("Tue, 10 Jun 2025 04:00:00 GMT"), or null. */
expect fun parseHttpDate(s: String): Instant?

/** [x] with one decimal in the phone's number format ("%.1f"). */
expect fun oneDecimal(x: Float): String

/** A count in the device's digits and grouping, for both visual and spoken labels. */
expect fun localizedInteger(value: Int): String


/** Base64 without line breaks. */
expect fun base64Encode(b: ByteArray): String

/** Base64 to bytes; line breaks and spaces are ignored. */
expect fun base64Decode(s: String): ByteArray

/** Form encoding as java.net.URLEncoder does it (space is "+"). */
expect fun urlEncode(s: String): String

/** The reverse of [urlEncode] ("+" is a space). */
expect fun urlDecode(s: String): String

/** The host of [url], or null. */
expect fun urlHost(url: String): String?

/** [href] resolved against [base] (a relative link on a page), or null. */
expect fun urlResolve(base: String, href: String): String?

/** A link taken apart: its host, path as written, and query parameters. */
class Url(val host: String?, val encodedPath: String, private val query: (String) -> String?) {
    fun queryParameter(name: String): String? = query(name)
}

/** [s] taken apart, or null when it isn't a link. */
expect fun parseUrl(s: String): Url?

/** HTML as plain text (Android's Html.fromHtml); [compact] off is its legacy mode, with more blank lines. */
expect fun htmlToText(s: String, compact: Boolean = true): String

/** The phone's language ("en"). */
expect fun deviceLanguage(): String

/** Whether this is a phone with little memory or few cores, where the on-device models are noticeably slow. */
expect fun isSlowPhone(): Boolean

/** Whether to do only the work that's needed soon: a slow phone, a hot one, or one saving its battery. */
fun shouldEaseOff(): Boolean = isSlowPhone() || savingPower()

/** Low power or thermal pressure, independent of the phone’s memory budget. */
expect fun savingPower(): Boolean

/** The CPU types this phone runs APKs for, best first; empty where apps don't come as APKs. */
expect fun deviceAbis(): List<String>

/** A language's name in the phone's language ("German"), or "" when unknown. */
expect fun languageName(code: String): String

/** Letters in [text] by Unicode script, lowercase ("latin", "hiragana", "han"…). */
expect fun scriptCounts(text: String): Map<String, Int>

/** [n] cryptographically random bytes. */
expect fun secureRandom(n: Int): ByteArray

expect fun sha256(b: ByteArray): ByteArray

/** AES-CBC with PKCS#5/7 padding (Nostr's NIP-04 messages). */
expect fun aesCbc(encrypt: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray

/** The app's private folder for files kept between runs. */
expect fun filesDir(): String

expect fun joinPath(dir: String, name: String): String

/** The file's text; fails when it's missing, as File.readText does. */
expect fun readFileText(path: String): String

expect fun writeFileText(path: String, text: String)

/** Runs blocking [block] so cancelling the coroutine interrupts it (runInterruptible), where the platform can. */
expect suspend fun <T> interruptible(context: kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext, block: () -> T): T

/** Characters as people see them (an emoji with a skin tone is one). */
expect fun graphemeCount(text: String): Int

/** The app's cache folder (the system may clear it). */
expect fun cacheDir(): String

/** Makes [path] and its parents, if missing. */
expect fun makeDirs(path: String)

/** [s] with letters and their accents as one character (Unicode NFC), so a name typed either way is the same name. */
expect fun composed(s: String): String
