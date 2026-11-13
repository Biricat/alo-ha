package app.marumaru

import java.util.Locale

actual typealias Lock = java.util.concurrent.locks.ReentrantLock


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
actual fun deleteFile(path: String) { java.io.File(path).deleteRecursively() }

actual fun fileExists(path: String) = java.io.File(path).exists()

actual fun renameFile(from: String, to: String): Boolean = java.io.File(to).parentFile?.mkdirs().let { java.io.File(from).renameTo(java.io.File(to)) }

actual fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray =
    javax.crypto.Mac.getInstance("HmacSHA256").apply { init(javax.crypto.spec.SecretKeySpec(key, "HmacSHA256")) }.doFinal(data)
