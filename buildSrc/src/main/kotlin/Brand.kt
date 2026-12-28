import java.io.File
import java.util.Properties

/** The app's settings: config/app.properties, with a fork's brand/app.properties on top. Wrong ones stop the build and say why. */
class Brand(root: File) {
    /** BRAND_FOLDER=none leaves a fork's settings out: the app's own tests expect Alo-ha's. */
    val folder = root.resolve(System.getenv("BRAND_FOLDER")?.ifEmpty { null } ?: "brand")
    /** What the generated code depends on, so a change is picked up. */
    val files = listOf(root.resolve("config/app.properties"), folder.resolve("app.properties")).filter { it.exists() }

    private val values: Map<String, String>

    init {
        fun read(f: File) = Properties().apply { f.reader(Charsets.UTF_8).use(::load) }.entries.associate { (k, v) -> k.toString() to v.toString().trim() }
        val base = read(files.first())
        val own = files.drop(1).map(::read).firstOrNull().orEmpty()
        val unknown = own.keys - base.keys
        check(unknown.isEmpty()) { "brand/app.properties: unknown setting ${unknown.joinToString()}. The settings are listed in config/app.properties." }
        // Each fork supplies its own reporting address and legal documents.
        val defaults = if (files.size > 1) base + mapOf(
            "app.repoId" to "", "app.contact" to "", "app.website" to "", "app.privacy" to "", "app.terms" to "",
        ) else base
        values = defaults + own
    }

    fun text(key: String) = values.getValue(key)
    fun on(key: String) = when (text(key)) { "true" -> true; "false" -> false; else -> error("$key must be true or false, not \"${text(key)}\".") }
    private fun match(key: String, r: Regex, what: String) = text(key).also { check(r.matches(it)) { "$key must be $what, not \"$it\"." } }
    private fun choice(key: String, vararg options: String) = text(key).also { check(it in options) { "$key must be ${options.joinToString(" or ")}, not \"$it\"." } }
    /** A comma-separated list, each from [known] and once. */
    private fun list(key: String, known: List<String>) = text(key).split(',').map { it.trim() }.filter { it.isNotEmpty() }.also {
        val wrong = it - known.toSet()
        check(wrong.isEmpty()) { "$key: there is no ${wrong.joinToString()}. You can use ${known.joinToString()}." }
        check(it.distinct() == it) { "$key: ${it.first { x -> it.count { y -> y == x } > 1 }} is there twice." }
    }
    private fun link(key: String) = match(key, Regex("""(https://\S+)?"""), "an https:// address, or empty")
    /** A server's address; one pasted with https:// or a slash at the end is fine. */
    private fun server(key: String) = text(key).removePrefix("https://").removeSuffix("/").lowercase().also {
        check(Regex("""([a-z0-9-]+(\.[a-z0-9-]+)+(:\d+)?)?""").matches(it)) { "$key must be a server's address like friends.example, or empty, not \"${text(key)}\"." }
    }

    val name = text("app.name").also { check(it.isNotEmpty()) { "app.name is empty." } }
    val id = match("app.id", Regex("""[a-zA-Z][a-zA-Z0-9]*(\.[a-zA-Z][a-zA-Z0-9]*)+"""), "like com.example.app: letters and digits, two parts or more")
    val version = match("app.version", Regex("""\d+(\.\d+)*"""), "like 1.2.0")
    val versionCode = match("app.versionCode", Regex("""[1-9]\d*"""), "a whole number").toInt()
    val scheme = match("app.scheme", Regex("""[a-z][a-z0-9+.-]*"""), "lowercase letters, digits, + - or .")
    val repo = match("app.repo", Regex("""([\w.-]+/[\w.-]+)?"""), "owner/name, or empty")
    val repoId = match("app.repoId", Regex("([1-9][0-9]*)?"), "a positive GitHub repository ID, or empty")
    /** A page of its own, or [file] in the repository on GitHub; empty where there's neither. */
    private fun page(key: String, file: String) = link(key).ifEmpty { if (repo.isEmpty()) "" else "https://github.com/$repo/$file" }
    val contact = match("app.contact", Regex("""(https://\S+|[^\s@/:]+@[^\s@/:]+\.[^\s@/:]+)?"""), "an https:// address or an email, or empty")
    val networks = list("networks", ALL_NETWORKS)
    val privateServer = server("private.server")
    val fcm = choice("push.provider", "none", "fcm") == "fcm"
    // Only the public build controls the website's Android association. A fork may set
    // its own About link without taking on App Links or registering this callback.
    val androidAuthHost = if (files.size == 1 && privateServer.isEmpty() && !fcm)
        Regex("""https://([a-z0-9-]+(?:\.[a-z0-9-]+)+)/?""").matchEntire(text("app.website"))?.groupValues?.get(1).orEmpty()
    else ""
    init {
        check(!fcm || (privateServer.isNotBlank() && on("feature.notifications"))) {
            "push.provider=fcm requires private.server and feature.notifications=true."
        }
    }
    init {
        check(networks.isNotEmpty() || privateServer.isNotEmpty() || on("feature.privateNetworks")) {
            "There's nothing to sign in to: name some networks, set private.server, or turn on feature.privateNetworks."
        }
    }
    private val relays = text("server.nostrRelays").split(',').map { it.trim() }.filter { it.isNotEmpty() }.also {
        check(it.all { r -> Regex("""wss://\S+""").matches(r) }) { "server.nostrRelays must be wss:// addresses, separated by commas." }
        check(it.isNotEmpty() || "Nostr" !in networks) { "Nostr needs at least one relay in server.nostrRelays." }
    }
    fun color(key: String) = match(key, Regex("""(#[0-9a-fA-F]{6})?"""), "a color like #0095F6, or empty").removePrefix("#").uppercase()

    /** The settings as Kotlin, for the shared code. */
    fun kotlin(): String {
        fun q(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""
        fun c(key: String) = color(key).let { if (it.isEmpty()) "null" else "0xFF$it" }
        // Header values are ASCII only.
        val plain = name.filter { it in ' '..'~' }.ifBlank { id }
        return """
            |package app.marumaru.config
            |
            |/** This app's settings, generated from config/app.properties and brand/app.properties. Change them there. */
            |object Brand {
            |    const val NAME = ${q(name)}
            |    /** [NAME] as servers see it. */
            |    const val AGENT = ${q(plain)}
            |    const val ID = ${q(id)}
            |    const val SCHEME = ${q(scheme)}
            |    const val REPO = ${q(repo)}
            |    const val REPO_ID = ${q(repoId)}
            |    const val TAGLINE = ${q(text("app.tagline"))}
            |    const val WEBSITE = ${q(link("app.website"))}
            |    const val ANDROID_AUTH_HOST = ${q(androidAuthHost)}
            |    const val CONTACT = ${q(contact)}
            |    const val PRIVACY = ${q(page("app.privacy", "blob/main/PRIVACY.md"))}
            |    const val TERMS = ${q(page("app.terms", "blob/main/TERMS.md"))}
            |    const val ISSUES = ${q(page("app.issues", "issues/new"))}
            |    const val SUPPORT = ${q(link("app.support"))}
            |    val networks = listOf<String>(${networks.joinToString { q(it) }})
            |    /** Network name to the server it's read from without an account, where one is set. */
            |    val servers = mapOf<String, String>(${SERVERS.map { it to server("server.${it.lowercase()}") }.filter { it.second.isNotEmpty() }.joinToString { (n, s) -> "${q(n)} to ${q(s)}" }})
            |    val relays = listOf<String>(${relays.joinToString { q(it) }})
            |    /** The app's own private network, or empty. */
            |    const val PRIVATE_SERVER = ${q(privateServer)}
            |    const val PRIVATE_NAME = ${q(text("private.name").ifEmpty { privateServer })}
            |    const val PRIVATE_SIGN_UP = ${on("private.signUp")}
            |    const val PRIVATE_NETWORKS = ${on("feature.privateNetworks")}
            |    const val DISCOVER = ${on("feature.discover")}
            |    const val FOR_YOU = ${on("feature.forYou")}
            |    const val CUSTOM_FEEDS = ${on("feature.customFeeds")}
            |    const val DEVICE_FOLLOWS = ${on("feature.deviceFollows")}
            |    const val FCM = $fcm
            |    const val NOTIFICATIONS = ${on("feature.notifications")}
            |    const val MESSAGES = ${on("feature.messages")}
            |    const val TRANSLATION = ${on("feature.translation")}
            |    const val TOPICS = ${on("feature.topics")}
            |    const val PICTURE_CHECKS = ${on("feature.pictureChecks")}
            |    const val YOUTUBE = ${on("feature.youtube")}
            |    const val UPDATES = ${on("feature.updates")}
            |    /** How a new install starts. */
            |    const val START_THEME = ${q(choice("start.theme", "system", "light", "dark", "black"))}
            |    const val START_AUTOPLAY = ${q(choice("start.autoplay", "always", "wifi", "never"))}
            |    const val START_TRANSLATION = ${on("start.translation")}
            |    /** Null: off on slow phones. */
            |    val startTopics: Boolean? = ${choice("start.topics", "true", "false", "auto").let { if (it == "auto") "null" else it }}
            |    val startPictureChecks: Boolean? = ${choice("start.pictureChecks", "true", "false", "auto").let { if (it == "auto") "null" else it }}
            |    val startFeeds = listOf<String>(${list("start.feeds", FEEDS).joinToString { q(it) }})
            |    /** ARGB, or null for the built-in color. */
            |    val primary: Long? = ${c("theme.primary")}
            |    val accent: Long? = ${c("theme.accent")}
            |    val darkBackground: Long? = ${c("theme.dark.background")}
            |    val darkText: Long? = ${c("theme.dark.text")}
            |    val darkMuted: Long? = ${c("theme.dark.muted")}
            |    val lightBackground: Long? = ${c("theme.light.background")}
            |    val lightText: Long? = ${c("theme.light.text")}
            |    val lightMuted: Long? = ${c("theme.light.muted")}
            |}
            |""".trimMargin()
    }

    private companion object {
        val ALL_NETWORKS = listOf("Bluesky", "Mastodon", "Misskey", "Pixelfed", "Lemmy", "PeerTube", "Nostr", "Friendica", "Hubzilla", "Loops")
        val SERVERS = ALL_NETWORKS - setOf("Bluesky", "Nostr")
        val FEEDS = listOf("Cats", "Dogs", "Art", "Photography", "Nature", "Space", "Music", "Gaming", "Books", "Food", "Science", "Tech", "Movies")
    }
}
