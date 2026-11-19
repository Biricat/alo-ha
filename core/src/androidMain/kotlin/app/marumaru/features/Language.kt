package app.marumaru.features

import kotlin.concurrent.Volatile
import app.marumaru.config.AppConfig
import app.marumaru.model.Post
import app.marumaru.net.get
import app.marumaru.net.json
import app.marumaru.net.post
import app.marumaru.net.time
import app.marumaru.Bergamot
import app.marumaru.FastText
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import java.util.Locale

/** Language identification (fastText) and translation (Bergamot), entirely on the device. */
object Lang {

    /** ISO 639 code, or null when the text is too short or mixed to tell. */
    suspend fun detect(text: String): String? {
        // Judge only the words: hashtags, mentions, links and emoji skew the guess, and SHOUTING confuses it.
        val words = wordsOf(text)
        if (words.count { it.isLetter() } < 3) return null
        val t = (if (words.count { it.isUpperCase() } > words.count { it.isLowerCase() }) words.lowercase() else words).take(500)
        val guess = FastText.detect(t)?.takeIf { it.second >= DETECT_MIN }?.first
        return guess ?: byScript(t)
    }

    private const val DETECT_MIN = 0.4f

    /**
     * Fallback when fastText can't say: languages that have their own script. Kana means Japanese even when
     * mixed with kanji; Han alone is taken as Chinese.
     */
    fun byScript(text: String): String? {
        val counts = HashMap<Character.UnicodeScript, Int>()
        text.codePoints().forEach { cp -> if (Character.isLetter(cp)) Character.UnicodeScript.of(cp).let { counts[it] = (counts[it] ?: 0) + 1 } }
        val letters = counts.values.sum().takeIf { it > 0 } ?: return null
        fun share(vararg s: Character.UnicodeScript) = s.sumOf { counts[it] ?: 0 }.toDouble() / letters
        return when {
            share(Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA) > 0.1 -> "ja"
            share(Character.UnicodeScript.HANGUL) > 0.3 -> "ko"
            share(Character.UnicodeScript.HAN) > 0.5 -> "zh"
            share(Character.UnicodeScript.THAI) > 0.5 -> "th"
            share(Character.UnicodeScript.ARABIC) > 0.5 -> "ar"
            share(Character.UnicodeScript.HEBREW) > 0.5 -> "he"
            share(Character.UnicodeScript.GREEK) > 0.5 -> "el"
            share(Character.UnicodeScript.DEVANAGARI) > 0.5 -> "hi"
            share(Character.UnicodeScript.CYRILLIC) > 0.5 -> "ru"
            else -> null
        }
    }

    /**
     * Sets each post's language from its text. The language a network reports is often the author's app or
     * account language, not what they wrote in (an English post tagged Portuguese), so the text wins when they disagree.
     */
    suspend fun tag(posts: List<Post>): List<Post> = kotlinx.coroutines.coroutineScope {
        // All at once, not one after another, and each post only once per run of the app.
        posts.map { p ->
            async {
                val seen = if (detected.containsKey(p.id)) detected[p.id]?.ifEmpty { null }
                    else runCatching { detect(listOfNotNull(p.title, p.text).joinToString("\n")) }.getOrNull().also { detected[p.id] = it.orEmpty(); saveSoon() }
                when {
                    seen == null -> p
                    p.lang == null || base(p.lang) != base(seen) -> p.copy(lang = seen)
                    else -> p
                }
            }
        }.awaitAll()
    }

    /**
     * Post id -> detected language ("" for none), so no post is detected twice. Kept on disk ([keepIn]) across
     * launches; the most recently used 20,000.
     */
    private val detected = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, String>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?) = size > AppConfig.LANGUAGES_KEEP
    })
    @Volatile private var file: java.io.File? = null
    private val saving = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    @Volatile private var saveQueued = false

    /** Loads what was detected before (in the background) and keeps saving it; readies the on-device models. */
    fun keepIn(ctx: android.content.Context) {
        FastText.init(ctx)
        Bergamot.init(ctx)
        HomeSoftware.keepIn(ctx.filesDir)
        file = java.io.File(ctx.filesDir, "languages.json")
        saving.launch {
            runCatching { json.decodeFromString<Map<String, String>>(file!!.readText()) }.getOrNull()?.let { saved -> saved.forEach { (k, v) -> detected.putIfAbsent(k, v) } }
        }
    }

    private fun saveSoon() {
        val f = file ?: return
        if (saveQueued) return
        saveQueued = true
        saving.launch {
            kotlinx.coroutines.delay(AppConfig.SAVE_DELAY_MS)
            saveQueued = false
            val snapshot = synchronized(detected) { LinkedHashMap(detected) }
            runCatching { f.writeText(json.encodeToString(snapshot)) }
        }
    }

    fun base(code: String) = code.substringBefore('-').lowercase()

    fun name(code: String): String = Locale.forLanguageTag(code).let { it.getDisplayLanguage(Locale.getDefault()).ifBlank { code } }

    val device: String get() = Locale.getDefault().language

    /** The language translations are written in; set from Settings (defaults to the phone's). */
    @Volatile var target: String = Locale.getDefault().language

    /** Languages offered for filtering and posting. */
    val all: List<String> by lazy {
        (Bergamot.languages + listOf("cy", "eo", "ga", "ht", "ka", "mk", "mt", "sw")).sortedBy { name(it) }
    }

    fun canTranslate(from: String?) = from != null && base(from) != base(target) && Bergamot.supports(from) && Bergamot.supports(target)

    /** Language pairs whose models are downloaded (or downloading) into the target language. */
    private val preparing = java.util.Collections.synchronizedSet(HashSet<String>())

    /**
     * Downloads the models for translating [from] into the target language, in the background, the first time a post
     * in that language turns up, so later posts in it translate at once.
     */
    fun prepare(from: String) {
        if (!canTranslate(from)) return
        val pair = "${base(from)}>$target"
        if (!preparing.add(pair)) return
        saving.launch {
            try { Bergamot.prepare(from, target) } catch (e: Exception) { preparing.remove(pair) }
        }
    }

    suspend fun translate(text: String, from: String): String {
        if (!canTranslate(from)) error("Can't translate from ${name(from)}.")
        // Only the words go through the translator; emoji, tags, mentions, links and custom emoji stay exactly as written.
        val parts = segments(text)
        val todo = parts.filter { (part, translate) -> translate && part.any { it.isLetter() } }.map { it.first.trim() }
        val done = Bergamot.translate(todo, from, target).iterator()
        return buildString {
            for ((part, translate) in parts) {
                if (!translate || part.none { it.isLetter() }) { append(part); continue }
                append(part.takeWhile { it.isWhitespace() })
                append(done.next())
                append(part.takeLastWhile { it.isWhitespace() })
            }
        }
    }

    private val keep = Regex(
        listOf(
            """https?://\S+""", // links
            """(?<![\w])@[\w.\-]+(?:@[\w\-]+(?:\.[\w\-]+)+)?""", // @mentions, @user@server
            """(?<![\w&/])#[\p{L}\p{N}_]+""", // #hashtags
            """:[A-Za-z0-9_+\-]+(?:@[\w.\-]+)?:""", // :custom_emoji: and Misskey :emoji@host:
            """\$\[[\w.,=\-]+""", // MFM effect openers
            """nostr:[a-z0-9]+""",
            // Emoji and other pictographs, with their joiners, variation selectors and skin tones.
            """(?:[\p{So}\p{Sk}\x{1F000}-\x{1FAFF}\x{2600}-\x{27BF}\x{1F1E6}-\x{1F1FF}][\x{FE0F}\x{200D}\x{1F3FB}-\x{1F3FF}\x{E0020}-\x{E007F}]*)+""",
        ).joinToString("|"),
    )

    /** The translatable words of [text], without tags, mentions, links or emoji. */
    fun wordsOf(text: String) = segments(text).filter { it.second }.joinToString(" ") { it.first.trim() }.trim()

    /** True when there's something to translate beyond tags and emoji. */
    fun hasWords(text: String) = wordsOf(text).count { it.isLetter() } >= 2

    /** [text] split into (part, translate?) pieces, in order; joining the parts gives the text back. */
    fun segments(text: String): List<Pair<String, Boolean>> {
        val out = mutableListOf<Pair<String, Boolean>>()
        var at = 0
        for (m in keep.findAll(text)) {
            if (m.range.first > at) out += text.substring(at, m.range.first) to true
            out += m.value to false
            at = m.range.last + 1
        }
        if (at < text.length) out += text.substring(at) to true
        return out
    }
}
