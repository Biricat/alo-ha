package app.marumaru

data class UserList(val id: String, val title: String)

/** Lists of people (Mastodon lists, Bluesky curation lists, Misskey user lists). */
object Lists {
    fun supported(n: Network) = n.client.lists != null

    private fun of(a: Account) = a.network.client.lists ?: error("${networkName(a.network, a.host)} doesn't have lists.")

    suspend fun lists(a: Account): List<UserList> = a.network.client.lists?.lists(a).orEmpty()
    suspend fun create(a: Account, title: String) = of(a).create(a, title)
    suspend fun delete(a: Account, l: UserList) = of(a).delete(a, l)

    /** Members, each with the id needed to remove them (Bluesky: the list-item record). */
    suspend fun members(a: Account, l: UserList): List<Pair<Person, String>> = of(a).members(a, l)
    suspend fun add(a: Account, l: UserList, person: Person) = of(a).add(a, l, person)
    suspend fun remove(a: Account, l: UserList, memberRef: String) = of(a).remove(a, l, memberRef)
}
