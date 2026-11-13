package app.marumaru

import com.github.javakeyring.Keyring
import java.io.File
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Accounts and AI keys on the desktop: an AES-256-GCM file in the app's own folder, its key in the system keychain
 * (keychains keep small items; the account list can be large). Without a keychain (some Linux setups) nothing is
 * written to disk and accounts last for the session.
 */
class DesktopAccountVault(private val dir: String = filesDir(), private val key: () -> ByteArray? = ::keychainKey) : AccountVault {
    private val session = SafeMap<String, String>()

    private fun file(name: String) = File(dir, "vault-$name.bin")

    private fun read(name: String): String? {
        val k = key() ?: return session[name]
        val raw = runCatching { file(name).readBytes() }.getOrNull() ?: return null
        return runCatching {
            Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, raw, 0, 12)) }
                .doFinal(raw, 12, raw.size - 12).decodeToString()
        }.getOrNull()
    }

    private fun write(name: String, value: String?) {
        val k = key()
        if (k == null) { if (value == null) session.remove(name) else session[name] = value; return }
        if (value == null) { file(name).delete(); return }
        val iv = ByteArray(12).also(SecureRandom()::nextBytes)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(k, "AES"), GCMParameterSpec(128, iv)) }
        File(dir).mkdirs()
        file(name).writeBytes(iv + c.doFinal(value.encodeToByteArray()))
    }

    override fun readAccounts() = read("accounts")
    override fun writeAccounts(json: String) = write("accounts", json)
    override var pending: String?
        get() = read("pending")
        set(v) = write("pending", v)
    override fun readSecret(name: String) = read("secret-$name")
    override fun writeSecret(name: String, value: String?) = write("secret-$name", value)
}

private const val SERVICE = "app.marumaru"

/** The vault's AES key from the system keychain, made on first use; null when there's no keychain. */
private fun keychainKey(): ByteArray? {
    val k = runCatching { Keyring.create() }.getOrNull() ?: return null
    return runCatching { Base64.getDecoder().decode(k.getPassword(SERVICE, "vault")) }.getOrNull()
        ?: runCatching { ByteArray(32).also(SecureRandom()::nextBytes).also { k.setPassword(SERVICE, "vault", Base64.getEncoder().encodeToString(it)) } }.getOrNull()
}
