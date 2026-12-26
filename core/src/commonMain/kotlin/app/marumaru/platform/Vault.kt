package app.marumaru.platform

/** Encrypts the saved accounts with a key only this app can use (Android Keystore, iOS Keychain). */
expect object Vault {
    fun seal(plain: String): String
    fun open(sealed: String): String
}
