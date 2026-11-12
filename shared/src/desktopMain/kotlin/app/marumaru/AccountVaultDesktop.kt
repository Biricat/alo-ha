package app.marumaru

/** Accounts and keys for this session only, until the OS keychain comes in step 8: nothing secret is written to disk. */
class SessionAccountVault : AccountVault {
    private var accounts: String? = null
    private val secrets = SafeMap<String, String>()
    override fun readAccounts() = accounts
    override fun writeAccounts(json: String) { accounts = json }
    override var pending: String? = null
    override fun readSecret(name: String) = secrets[name]
    override fun writeSecret(name: String, value: String?) { if (value == null) secrets.remove(name) else secrets[name] = value }
}
