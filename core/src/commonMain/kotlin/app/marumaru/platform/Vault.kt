package app.marumaru.platform

/** The purpose is authenticated so a valid record cannot be moved to a different store. */
enum class VaultPurpose(internal val context: String) {
    Accounts("accounts-v2"), Pending("pending-v2"), Drafts("drafts-v2"),
}

/** Keystore on Android and a device-only Keychain entry on iOS. */
expect object Vault {
    fun seal(plain: String, purpose: VaultPurpose): String
    fun open(sealed: String, purpose: VaultPurpose): String

    /** Only the old account preference can be migrated. Never fall back here on a failed authentication. */
    internal fun openLegacyAccounts(sealed: String): String
}

/** Serialize reads and writes of the account list without holding the app's shared memory lock during I/O. */
internal expect fun <T> withAccountLock(block: () -> T): T
