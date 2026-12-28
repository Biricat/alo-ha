package app.marumaru.platform

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import java.time.ZonedDateTime
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.time.format.DateTimeFormatter
import kotlin.time.Instant
import kotlin.time.toKotlinInstant

internal actual val isIos = false

internal actual fun handlesVerifiedLink(url: String): Boolean {
    // Earlier versions cannot distinguish verification from a user's manual association.
    if (Build.VERSION.SDK_INT < 31) return false
    return try {
        val context = AppContext.context
        if ((context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0) return false
        val uri = Uri.parse(url)
        val host = uri.host ?: return false
        val state = context.getSystemService(DomainVerificationManager::class.java)
            ?.getDomainVerificationUserState(context.packageName) ?: return false
        val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
        state.isLinkHandlingAllowed &&
            state.hostToStateMap[host] == DomainVerificationUserState.DOMAIN_STATE_VERIFIED &&
            intent.resolveActivity(context.packageManager)?.packageName == context.packageName
    } catch (_: Exception) {
        false
    }
}

actual fun parseHttpDate(s: String): Instant? =
    runCatching { ZonedDateTime.parse(s, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant().toKotlinInstant() }.getOrNull()

actual fun oneDecimal(x: Float): String = "%.1f".format(x)

// NumberFormat is mutable. Keep a formatter per thread and refresh it on a locale change.
private val integers = ThreadLocal<Pair<java.util.Locale, java.text.NumberFormat>>()

actual fun localizedInteger(value: Int): String {
    val locale = java.util.Locale.getDefault(java.util.Locale.Category.FORMAT)
    val format = integers.get()?.takeIf { it.first == locale }?.second
        ?: java.text.NumberFormat.getIntegerInstance(locale).also { integers.set(locale to it) }
    return format.format(value)
}


private val slow by lazy {
    val m = AppContext.context.getSystemService(android.app.ActivityManager::class.java)
    val total = android.app.ActivityManager.MemoryInfo().also { m.getMemoryInfo(it) }.totalMem
    m.isLowRamDevice || total < 4_500_000_000L || Runtime.getRuntime().availableProcessors() <= 4
}

actual fun isSlowPhone(): Boolean = runCatching { slow }.getOrDefault(false)

actual fun savingPower(): Boolean = runCatching {
    val p = AppContext.context.getSystemService(android.os.PowerManager::class.java)
    p.isPowerSaveMode || android.os.Build.VERSION.SDK_INT >= 29 && p.currentThermalStatus >= android.os.PowerManager.THERMAL_STATUS_SEVERE
}.getOrDefault(false)

actual fun deviceAbis(): List<String> = android.os.Build.SUPPORTED_ABIS.toList()

actual fun base64Encode(b: ByteArray): String = java.util.Base64.getEncoder().encodeToString(b)

// The MIME decoder skips line breaks and spaces, as android.util.Base64.DEFAULT does.
actual fun base64Decode(s: String): ByteArray = java.util.Base64.getMimeDecoder().decode(s)

actual fun urlEncode(s: String): String = java.net.URLEncoder.encode(s, "UTF-8")

actual fun urlDecode(s: String): String = java.net.URLDecoder.decode(s, "UTF-8")

actual fun urlHost(url: String): String? = runCatching { java.net.URI(url).host }.getOrNull()

actual fun urlResolve(base: String, href: String): String? = runCatching { java.net.URI(base).resolve(href).toString() }.getOrNull()

// Web links as OkHttp reads them (as before); other schemes (the marumaru:// sign-in redirect) as Android does.
actual fun parseUrl(s: String): Url? = s.toHttpUrlOrNull()?.let { u -> Url(u.host, u.encodedPath) { u.queryParameter(it) } }
    ?: android.net.Uri.parse(s).let { u -> Url(u.host, u.encodedPath.orEmpty()) { u.getQueryParameter(it) } }

actual fun htmlToText(s: String, compact: Boolean): String =
    android.text.Html.fromHtml(s, if (compact) android.text.Html.FROM_HTML_MODE_COMPACT else android.text.Html.FROM_HTML_MODE_LEGACY).toString()

actual fun deviceLanguage(): String = java.util.Locale.getDefault().language

actual fun languageName(code: String): String = java.util.Locale.forLanguageTag(code).getDisplayLanguage(java.util.Locale.getDefault())

actual fun scriptCounts(text: String): Map<String, Int> {
    val counts = HashMap<String, Int>()
    text.codePoints().forEach { cp -> if (Character.isLetter(cp)) Character.UnicodeScript.of(cp).name.lowercase().let { counts[it] = (counts[it] ?: 0) + 1 } }
    return counts
}

private val random = java.security.SecureRandom()

actual fun secureRandom(n: Int): ByteArray = ByteArray(n).also(random::nextBytes)

actual fun sha256(b: ByteArray): ByteArray = java.security.MessageDigest.getInstance("SHA-256").digest(b)

actual fun aesCbc(encrypt: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray =
    javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
        init(if (encrypt) javax.crypto.Cipher.ENCRYPT_MODE else javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.IvParameterSpec(iv))
    }.doFinal(data)

actual fun filesDir(): String = AppContext.context.filesDir.path

actual fun joinPath(dir: String, name: String): String = java.io.File(dir, name).path

actual fun readFileText(path: String): String = java.io.File(path).readText()

actual fun writeFileText(path: String, text: String) = java.io.File(path).writeText(text)

actual suspend fun <T> interruptible(context: kotlin.coroutines.CoroutineContext, block: () -> T): T = kotlinx.coroutines.runInterruptible(context, block)

actual fun graphemeCount(text: String): Int {
    val it = java.text.BreakIterator.getCharacterInstance().apply { setText(text) }
    var n = 0
    while (it.next() != java.text.BreakIterator.DONE) n++
    return n
}

actual fun cacheDir(): String = AppContext.context.cacheDir.path

actual fun makeDirs(path: String) { java.io.File(path).mkdirs() }

actual fun composed(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFC)
