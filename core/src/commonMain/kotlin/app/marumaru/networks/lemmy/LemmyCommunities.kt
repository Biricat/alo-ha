package app.marumaru

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/** Running Lemmy communities you moderate: removing, locking and pinning posts, bans, reports, settings, moderators. */
object LemmyCommunities {

    suspend fun moderates(a: Account): List<Groups.Moderated> = Req("https://${a.host}/api/v3/site").fetch(a.token)["my_user"]["moderates"].list.mapNotNull { m ->
        val c = m["community"]
        Groups.Moderated(a.key, c["id"].int ?: return@mapNotNull null, "${c["name"].str}@${cleanHost(c["actor_id"].str.orEmpty())}")
    }

    private suspend fun lemmy(a: Account, path: String, body: kotlinx.serialization.json.JsonObject) = Req("https://${a.host}/api/v3/$path").post(jsonBody(body)).fetch(a.token)

    private fun isComment(p: Post) = p.id.startsWith("lemmy-c:")

    suspend fun remove(a: Account, p: Post, removed: Boolean, reason: String) {
        val id = LemmyClient.idOn(a, p).toInt()
        if (isComment(p)) lemmy(a, "comment/remove", buildJsonObject { put("comment_id", id); put("removed", removed); put("reason", reason) })
        else lemmy(a, "post/remove", buildJsonObject { put("post_id", id); put("removed", removed); put("reason", reason) })
    }

    suspend fun lock(a: Account, p: Post, on: Boolean) { lemmy(a, "post/lock", buildJsonObject { put("post_id", LemmyClient.idOn(a, p).toInt()); put("locked", on) }) }

    suspend fun feature(a: Account, p: Post, on: Boolean) {
        lemmy(a, "post/feature", buildJsonObject { put("post_id", LemmyClient.idOn(a, p).toInt()); put("featured", on); put("feature_type", "Community") })
    }

    private suspend fun personId(a: Account, handle: String) =
        Req("https://${a.host}/api/v3/user?${query("username" to handle.removePrefix("@"))}").fetch(a.token)["person_view"]["person"]["id"].int ?: error("${a.host} couldn't find $handle.")

    /** Bans [handle] (name@server) from community [id], or lifts the ban. [removeData] also takes down what they posted there. */
    suspend fun ban(a: Account, id: Int, handle: String, on: Boolean, removeData: Boolean = false, reason: String = "") {
        lemmy(a, "community/ban_user", buildJsonObject {
            put("community_id", id); put("person_id", personId(a, handle)); put("ban", on); put("remove_data", removeData); put("reason", reason)
        })
    }

    suspend fun reports(a: Account, id: Int): List<Groups.Report> {
        val h = "https://${a.host}/api/v3"
        val posts = Req("$h/post/report/list?community_id=$id&unresolved_only=true&limit=50").fetch(a.token)["post_reports"].list.map { r ->
            Groups.Report(r["post_report"]["id"].int ?: 0, false, r["post_report"]["reason"].str.orEmpty(), "@${r["creator"]["name"].str}@${cleanHost(r["creator"]["actor_id"].str.orEmpty())}",
                lemmyPost(r, a.host, a.key), null)
        }
        val comments = Req("$h/comment/report/list?community_id=$id&unresolved_only=true&limit=50").fetch(a.token)["comment_reports"].list.map { r ->
            val c = r["comment"]
            Groups.Report(r["comment_report"]["id"].int ?: 0, true, r["comment_report"]["reason"].str.orEmpty(), "@${r["creator"]["name"].str}@${cleanHost(r["creator"]["actor_id"].str.orEmpty())}",
                lemmyComment(buildJsonObject {
                    put("comment", c ?: kotlinx.serialization.json.JsonNull); put("creator", r["comment_creator"] ?: kotlinx.serialization.json.JsonNull)
                    put("post", r["post"] ?: kotlinx.serialization.json.JsonNull); put("community", r["community"] ?: kotlinx.serialization.json.JsonNull)
                }, a.host, a.key), c["content"].str)
        }
        return posts + comments
    }

    suspend fun resolve(a: Account, r: Groups.Report) {
        Req("https://${a.host}/api/v3/${if (r.isComment) "comment" else "post"}/report/resolve").method("PUT", jsonBody(buildJsonObject { put("report_id", r.id); put("resolved", true) })).fetch(a.token)
    }


    suspend fun community(a: Account, id: Int): Groups.Community {
        val r = Req("https://${a.host}/api/v3/community?id=$id").fetch(a.token)
        val c = r["community_view"]["community"]
        val mods = r["moderators"].list.map { "${it["moderator"]["name"].str}@${cleanHost(it["moderator"]["actor_id"].str.orEmpty())}" }
        // Lemmy has no list of bans; the mod log has each one, newest first, so the first entry per person is where it stands.
        val banned = runCatching {
            Req("https://${a.host}/api/v3/modlog?community_id=$id&type_=ModBanFromCommunity&limit=50").fetch(a.token)["banned_from_community"].list
                .map { "${it["banned_person"]["name"].str}@${cleanHost(it["banned_person"]["actor_id"].str.orEmpty())}" to it["mod_ban_from_community"]["banned"].bool }
                .distinctBy { it.first }.filter { it.second }.map { it.first }
        }.getOrDefault(emptyList())
        return Groups.Community(Groups.Settings(c["title"].str.orEmpty(), c["description"].str.orEmpty(), c["nsfw"].bool, c["posting_restricted_to_mods"].bool), mods, banned)
    }

    suspend fun save(a: Account, id: Int, s: Groups.Settings) {
        Req("https://${a.host}/api/v3/community").method("PUT", jsonBody(buildJsonObject {
            put("community_id", id); put("title", s.title); put("description", s.description); put("nsfw", s.nsfw); put("posting_restricted_to_mods", s.modsOnly)
        })).fetch(a.token)
    }

    suspend fun setModerator(a: Account, id: Int, handle: String, on: Boolean) {
        lemmy(a, "community/mod", buildJsonObject { put("community_id", id); put("person_id", personId(a, handle)); put("added", on) })
    }

    /** Starts a Lemmy community on [a]'s server, with you as its first moderator. */
    suspend fun create(a: Account, name: String, title: String, description: String, nsfw: Boolean): Showcase {
        val c = lemmy(a, "community", buildJsonObject {
            put("name", name.trim().lowercase()); put("title", title.trim().ifBlank { name.trim() }); put("nsfw", nsfw)
            if (description.isNotBlank()) put("description", description.trim())
        })["community_view"]["community"]
        val full = "${c["name"].str}@${a.host}"
        return Showcase(Network.Lemmy, "community", c["id"].str.orEmpty(), a.host, c["title"].str.orEmpty(), "c/$full", null, full)
    }
}
