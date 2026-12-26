import java.io.File
import java.util.Properties

/** The app's settings: config/app.properties, with a fork's brand/app.properties on top. Wrong ones stop the build and say why. */
class Brand(root: File) {
    val folder = root.resolve("brand")
    /** What the generated code depends on, so a change is picked up. */
    val files = listOf(root.resolve("config/app.properties"), folder.resolve("app.properties")).filter { it.exists() }

    private val values: Map<String, String>

    init {
        fun read(f: File) = Properties().apply { f.reader(Charsets.UTF_8).use(::load) }.entries.associate { (k, v) -> k.toString() to v.toString().trim() }
        val base = read(files.first())
        val own = files.drop(1).map(::read).firstOrNull().orEmpty()
        val unknown = own.keys - base.keys
        check(unknown.isEmpty()) { "brand/app.properties: unknown setting ${unknown.joinToString()}. The settings are listed in config/app.properties." }
        values = base + own
    }

    fun text(key: String) = values.getValue(key)
    fun on(key: String) = when (text(key)) { "true" -> true; "false" -> false; else -> error("$key must be true or false, not \"${text(key)}\".") }
    private fun match(key: String, r: Regex, what: String) = text(key).also { check(r.matches(it)) { "$key must be $what, not \"$it\"." } }

    val name = text("app.name").also { check(it.isNotEmpty()) { "app.name is empty." } }
    val id = match("app.id", Regex("""[a-zA-Z][a-zA-Z0-9]*(\.[a-zA-Z][a-zA-Z0-9]*)+"""), "like com.example.app: letters and digits, two parts or more")
    val version = match("app.version", Regex("""\d+(\.\d+)*"""), "like 1.2.0")
    val versionCode = match("app.versionCode", Regex("""[1-9]\d*"""), "a whole number").toInt()
    val scheme = match("app.scheme", Regex("""[a-z][a-z0-9+.-]*"""), "lowercase letters, digits, + - or .")
    val repo = match("app.repo", Regex("""([\w.-]+/[\w.-]+)?"""), "owner/name, or empty")
    val support = match("app.support", Regex("""(https://\S+)?"""), "an https:// address, or empty")
    val networks = text("networks").split(',').map { it.trim() }.filter { it.isNotEmpty() }.also {
        val wrong = it - ALL_NETWORKS
        check(wrong.isEmpty()) { "networks: no such network ${wrong.joinToString()}. There are ${ALL_NETWORKS.joinToString()}." }
        check(it.isNotEmpty() && it.distinct() == it) { "networks needs at least one, each once." }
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
            |    const val SUPPORT = ${q(support)}
            |    val networks = listOf(${networks.joinToString { q(it) }})
            |    const val PRIVATE_NETWORKS = ${on("feature.privateNetworks")}
            |    const val MESSAGES = ${on("feature.messages")}
            |    const val TRANSLATION = ${on("feature.translation")}
            |    const val TOPICS = ${on("feature.topics")}
            |    const val PICTURE_CHECKS = ${on("feature.pictureChecks")}
            |    const val YOUTUBE = ${on("feature.youtube")}
            |    const val UPDATES = ${on("feature.updates")}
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
    }
}
