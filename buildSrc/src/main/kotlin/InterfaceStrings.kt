import java.io.File
import java.util.Properties

/** Compile UI messages to Kotlin so callbacks, accessibility and Compose use the same catalog.
 * A translation may reorder named arguments. Values are inserted once, never parsed as messages.
 */
object InterfaceStrings {
    private val placeholder = Regex("\\{([a-z][A-Za-z0-9]*)}")
    private fun names(value: String) = placeholder.findAll(value).map { it.groupValues[1] }.toSet()

    private fun read(file: File): Map<String, String> {
        val entries = object : Properties() {
            override fun put(key: Any, value: Any): Any? {
                require(!containsKey(key)) { "${file.name}: duplicate key $key" }
                return super.put(key, value)
            }
        }
        file.reader(Charsets.UTF_8).use { entries.load(it) }
        return entries.stringPropertyNames().sorted().associateWith { key ->
            val text = entries.getProperty(key)
            require(key.matches(Regex("[a-z][A-Za-z0-9]*([.](zero|one|two|few|many|other))?"))) { "${file.name}: invalid key $key" }
            val plain = placeholder.replace(text, "")
            require(text.isNotBlank() && '{' !in plain && '}' !in plain) { "${file.name}: invalid message $key" }
            text
        }
    }

    private fun literal(value: String): String {
        val safe = value.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$")
            .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
        return "\"" + placeholder.replace(safe) { "\${" + it.groupValues[1] + "}" } + "\""
    }

    private val properNames = setOf(
        "Bluesky", "Mastodon", "Misskey", "Nostr", "Lemmy", "Threads", "Pixelfed", "PeerTube", "Hubzilla",
        "Friendica", "Loops", "Sharkey", "Iceshrimp", "CherryPick", "Firebase", "Google", "GitHub", "Android", "iOS",
    )

    private fun pseudo(text: String): String {
        val vowels = "aeiouAEIOU"
        val accents = "áëîõüÁËÎÕÜ"
        val words = Regex("\\{[a-z][A-Za-z0-9]*}|[a-zA-Z]+")
        return "⟦" + words.replace(text) { word ->
            if (word.value.startsWith("{") || word.value in properNames) word.value else buildString {
                for (c in word.value) {
                    val i = vowels.indexOf(c)
                    if (i < 0) append(c) else append(accents[i]).append(c)
                }
            }
        } + "⟧"
    }

    fun generate(directory: File, preview: Boolean): String = buildString {
        val english = read(directory.resolve("en.properties"))
        appendLine("package app.marumaru.i18n")
        fun messages(locale: String, translations: Map<String, String>) {
            val base = locale == "en"
            val modifier = if (base) "open" else "override"
            appendLine(if (base) "open class UiStrings {" else "private object Strings_${locale.replace('-', '_')} : UiStrings() {")
            val forms = translations.filterKeys { '.' in it }.entries.groupBy { it.key.substringBefore('.') }
            forms.forEach { (key, entries) ->
                val original = requireNotNull(english["$key.other"]) { "$locale: unknown plural $key" }
                require(key !in english && names(original) == setOf("count")) { "Invalid plural $key" }
                val other = requireNotNull(translations["$key.other"]) { "$locale: missing $key.other" }
                val defaultCount = if (base) " = app.marumaru.platform.localizedInteger(quantity)" else ""
                val language = if (locale == "pt-PT") locale else locale.substringBefore('-')
                appendLine("    $modifier fun $key(quantity: Int, count: String$defaultCount): String = when (cardinal(\"$language\", quantity)) {")
                for ((id, text) in entries) {
                    require(names(text) == names(original)) { "$locale: $id expects {count}" }
                    val form = id.substringAfter('.')
                    if (form != "other") appendLine("        \"$form\" -> ${literal(text)}")
                }
                appendLine("        else -> ${literal(other)}")
                appendLine("    }")
            }
            translations.filterKeys { '.' !in it }.forEach { (key, text) ->
                val original = requireNotNull(english[key]) { "$locale: unknown key $key" }
                val args = names(original)
                require(names(text) == args) { "$locale: $key expects $args, found ${names(text)}" }
                val member = if (args.isEmpty()) "val $key: String get()" else
                    "fun $key(" + args.joinToString { "$it: Any?" } + "): String"
                appendLine("    $modifier $member = ${literal(text)}")
            }
            appendLine("}")
        }
        messages("en", english)
        val locales = directory.listFiles().orEmpty().filter { it.extension == "properties" && it.name != "en.properties" }.sorted()
        for (file in locales) {
            val locale = file.nameWithoutExtension
            require(locale.matches(Regex("[a-z]{2,3}(-[A-Z]{2})?"))) { "Invalid locale: $locale" }
            messages(locale, read(file))
        }
        if (preview) messages("preview", english.mapValues { pseudo(it.value) })
        appendLine("private val english = UiStrings()")
        appendLine("internal fun stringsFor(tag: String): UiStrings = when (tag) {")
        if (preview) appendLine("    \"en-XA\" -> Strings_preview")
        for (file in locales) {
            val locale = file.nameWithoutExtension
            appendLine("    \"$locale\" -> Strings_${locale.replace('-', '_')}")
        }
        appendLine("    else -> if ('-' in tag) stringsFor(tag.substringBeforeLast('-')) else english")
        appendLine("}")
        appendLine("internal const val previewStrings = $preview")
    }
}
