package app.marumaru.platform

/** Encrypts the saved accounts with a key only this app can use (Android Keystore, iOS Keychain). */
expect object Vault {
    fun seal(plain: String): String
    fun open(sealed: String): String
}

/** Serialize reads and writes of the account list without holding the app's shared memory lock during I/O. */
internal expect fun <T> withAccountLock(block: () -> T): T
