package app.marumaru

import kotlinx.coroutines.IO

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

/** Language identification (fastText) and translation (Bergamot), entirely on the device. */
object Lang {

    /** ISO 639 code, or null when the text is too short or mixed to tell. */
    suspend fun detect(text: String): String? {
        // Judge only the words: hashtags, mentions, links and emoji skew the guess, and SHOUTING confuses it.
        val words = wordsOf(text)
        if (words.count { it.isLetter() } < 3) return null
        val t = (if (words.count { it.isUpperCase() } > words.count { it.isLowerCase() }) words.lowercase() else words).take(500)
        val guess = OnDevice.detectLanguage(t)?.takeIf { it.second >= DETECT_MIN }?.first
        return guess ?: byScript(t)
    }

    private const val DETECT_MIN = 0.4f

    /**
     * Fallback when fastText can't say: languages that have their own script. Kana means Japanese even when
     * mixed with kanji; Han alone is taken as Chinese.
     */
    fun byScript(text: String): String? {
        val counts = HashMap<String, Int>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            val cp = if (c.isHighSurrogate() && i + 1 < text.length) ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00) + 0x10000 else c.code
            i += if (cp > 0xFFFF) 2 else 1
            if (cp <= 0xFFFF && !cp.toChar().isLetter() && cp !in 0x3040..0x30FF) continue
            val script = when (cp) {
                in 0x3040..0x309F -> "hiragana"; in 0x30A0..0x30FF, in 0x31F0..0x31FF -> "katakana"
                in 0xAC00..0xD7AF, in 0x1100..0x11FF, in 0x3130..0x318F -> "hangul"
                in 0x4E00..0x9FFF, in 0x3400..0x4DBF, in 0x20000..0x2FA1F, in 0xF900..0xFAFF -> "han"
                in 0x0E00..0x0E7F -> "thai"; in 0x0600..0x06FF, in 0x0750..0x077F, in 0xFB50..0xFDFF, in 0xFE70..0xFEFF -> "arabic"
                in 0x0590..0x05FF -> "hebrew"; in 0x0370..0x03FF, in 0x1F00..0x1FFF -> "greek"
                in 0x0900..0x097F -> "devanagari"; in 0x0400..0x04FF, in 0x0500..0x052F -> "cyrillic"
                else -> "other"
            }
            counts[script] = (counts[script] ?: 0) + 1
        }
        val letters = counts.values.sum().takeIf { it > 0 } ?: return null
        fun share(vararg s: String) = s.sumOf { counts[it] ?: 0 }.toDouble() / letters
        return when {
            share("hiragana", "katakana") > 0.1 -> "ja"
            share("hangul") > 0.3 -> "ko"
            share("han") > 0.5 -> "zh"
            share("thai") > 0.5 -> "th"
            share("arabic") > 0.5 -> "ar"
            share("hebrew") > 0.5 -> "he"
            share("greek") > 0.5 -> "el"
            share("devanagari") > 0.5 -> "hi"
            share("cyrillic") > 0.5 -> "ru"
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
                val known = detectedLock.withLock { detected.remove(p.id)?.also { detected[p.id] = it } }
                val seen = if (known != null) known.ifEmpty { null }
                    else runCatching { detect(listOfNotNull(p.title, p.text).joinToString("\n")) }.getOrNull().also { keep(p.id, it.orEmpty()) }
                when {
                    seen == null -> p
                    p.lang == null || base(p.lang!!) != base(seen) -> p.copy(lang = seen)
                    else -> p
                }
            }
        }.awaitAll()
    }

    /**
     * Post id -> detected language ("" for none), so no post is detected twice. Kept on disk across launches; the
     * most recently used 20,000.
     */
    private val detected = LinkedHashMap<String, String>()
    private val detectedFile get() = joinPath(filesDir(), "languages.json")
    private val detectedLock = Lock()
    private val saving = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
    @kotlin.concurrent.Volatile private var saveQueued = false

    /** Loads what was detected before, in the background (lookups before it finishes just miss). */
    fun load() {
        saving.launch {
            val saved = runCatching { json.decodeFromString<Map<String, String>>(readFileText(detectedFile)!!) }.getOrNull() ?: return@launch
            detectedLock.withLock { saved.forEach { (k, v) -> if (k !in detected) detected[k] = v } }
        }
    }

    private fun keep(id: String, lang: String) {
        detectedLock.withLock {
            detected.remove(id)
            detected[id] = lang
            while (detected.size > 20_000) detected.remove(detected.keys.first())
        }
        saveSoon()
    }

    private fun saveSoon() {
        if (saveQueued) return
        saveQueued = true
        saving.launch {
            kotlinx.coroutines.delay(3_000)
            saveQueued = false
            val snapshot = detectedLock.withLock { LinkedHashMap(detected) }
            runCatching { writeFileText(detectedFile, json.encodeToString(snapshot)) }
        }
    }

    fun base(code: String) = code.substringBefore('-').lowercase()

    fun name(code: String): String = languageName(code)

    val device: String get() = deviceLanguage()

    /** The language translations are written in; set from Settings (defaults to the phone's). */
    var target: String
        get() = Locales.target
        set(v) { Locales.target = v }

    /** Languages offered for filtering and posting. */
    val all: List<String> by lazy {
        (OnDevice.translationLanguages + listOf("cy", "eo", "ga", "ht", "ka", "mk", "mt", "sw")).sortedBy { name(it) }
    }

    fun canTranslate(from: String?) = from != null && base(from) != base(target) && OnDevice.canTranslate(from) && OnDevice.canTranslate(target)

    /** Language pairs whose models are downloaded (or downloading) into the target language. */
    private val preparing = SafeSet<String>()

    /**
     * Downloads the models for translating [from] into the target language, in the background, the first time a post
     * in that language turns up, so later posts in it translate at once.
     */
    fun prepare(from: String) {
        if (!canTranslate(from)) return
        val pair = "${base(from)}>$target"
        if (!preparing.add(pair)) return
        saving.launch {
            try { OnDevice.prepareTranslation(from, target) } catch (e: Exception) { preparing.remove(pair) }
        }
    }

    suspend fun translate(text: String, from: String): String {
        if (!canTranslate(from)) error("Can't translate from ${name(from)}.")
        // Only the words go through the translator; emoji, tags, mentions, links and custom emoji stay exactly as written.
        val parts = segments(text)
        val todo = parts.filter { (part, translate) -> translate && part.any { it.isLetter() } }.map { it.first.trim() }
        val done = OnDevice.translate(todo, from, target).iterator()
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
            // Ranges above U+FFFF are written as the characters themselves (U+1F000-U+1FAFF, skin tones U+1F3FB-U+1F3FF,
            // tags U+E0020-U+E007F): Kotlin/Native's regex has no \x{...} escapes and matches whole code points.
            """(?:[\p{So}\p{Sk}\u2600-\u27BF🀀-🫿][\uFE0F\u200D🏻-🏿󠀠-󠁿]*)+""",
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
