package app.marumaru

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.cookies.HttpCookies
import java.util.Locale

actual typealias Lock = java.util.concurrent.locks.ReentrantLock

actual suspend fun <T> blocking(block: () -> T): T = kotlinx.coroutines.runInterruptible(kotlinx.coroutines.Dispatchers.IO) { block() }

actual fun deviceLanguage(): String = Locale.getDefault().language
actual fun languageName(code: String): String = Locale.forLanguageTag(code).let { it.getDisplayLanguage(Locale.getDefault()).ifBlank { code } }

actual fun readFileText(path: String): String? = java.io.File(path).takeIf { it.exists() }?.readText()
actual fun writeFileText(path: String, text: String) { java.io.File(path).apply { parentFile?.mkdirs() }.writeText(text) }
actual fun joinPath(dir: String, name: String): String = java.io.File(dir, name).path

private val random = java.security.SecureRandom()
actual fun secureRandom(n: Int): ByteArray = ByteArray(n).also(random::nextBytes)
actual fun sha256(b: ByteArray): ByteArray = java.security.MessageDigest.getInstance("SHA-256").digest(b)

actual fun aesCbc(encrypt: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray =
    javax.crypto.Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
        init(if (encrypt) javax.crypto.Cipher.ENCRYPT_MODE else javax.crypto.Cipher.DECRYPT_MODE, javax.crypto.spec.SecretKeySpec(key, "AES"), javax.crypto.spec.IvParameterSpec(iv))
    }.doFinal(data)

actual fun newCookieClient(): HttpClient = HttpClient(OkHttp) {
    engine { preconfigured = http }
    install(HttpCookies)
}
