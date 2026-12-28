package app.marumaru.platform

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** AES-256-GCM with a key held by the Android Keystore; the app can use the key but never read it. */
actual object Vault {
    // The key's name from before the app was called Alo-ha; renaming it would lose access to saved accounts.
    private const val ALIAS = "Alo-ha-accounts"

    @Synchronized
    private fun key(create: Boolean): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        check(create && !ks.containsAlias(ALIAS)) { "Account key unavailable" }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build(),
            )
            generateKey()
        }
    }

    actual fun seal(plain: String, purpose: VaultPurpose): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key(create = true)) }
        c.updateAAD(purpose.context.encodeToByteArray())
        val ct = c.doFinal(plain.toByteArray())
        return Base64.encodeToString(c.iv + ct, Base64.NO_WRAP)
    }

    actual fun open(sealed: String, purpose: VaultPurpose) = decrypt(sealed, purpose)
    internal actual fun openLegacyAccounts(sealed: String) = decrypt(sealed, null)

    private fun decrypt(sealed: String, purpose: VaultPurpose?): String {
        val raw = Base64.decode(sealed, Base64.NO_WRAP)
        require(raw.size >= 12 + 16)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(create = false), GCMParameterSpec(128, raw, 0, 12)) }
        if (purpose != null) c.updateAAD(purpose.context.encodeToByteArray())
        return String(c.doFinal(raw, 12, raw.size - 12))
    }
}

private val accountLock = Any()
internal actual fun <T> withAccountLock(block: () -> T): T = kotlin.synchronized(accountLock, block)
