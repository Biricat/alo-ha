package app.marumaru.features

import app.marumaru.model.Account
import app.marumaru.model.Notice
import app.marumaru.platform.sha256

/** Opaque routing metadata. Resolve against current accounts and a fresh server response.
 * A routing key alone never grants access to a post or contains the alert preview. */
object InboxTarget {
    private fun digest(value: String) = sha256(value.encodeToByteArray()).toHexString()

    fun prefix(account: Account) = digest(account.key) + "."

    fun id(account: Account, event: Notice): String =
        prefix(account) + digest(event.id)

    fun account(id: String, accounts: List<Account>): Account? {
        if (id.length != 129 || id[64] != '.') return null
        val key = id.substringBefore('.')
        return accounts.singleOrNull { digest(it.key) == key }
    }

    fun resolve(id: String, reader: Account, page: List<Notice>): Notice? =
        page.firstOrNull {
            it.network == reader.network && it.id.startsWith(reader.key + ":") &&
                (it.post?.via == null || it.post?.via == reader.key) &&
                (it.who?.via == null || it.who?.via == reader.key) && InboxTarget.id(reader, it) == id
        }
}
