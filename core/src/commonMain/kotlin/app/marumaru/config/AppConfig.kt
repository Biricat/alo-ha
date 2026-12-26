package app.marumaru.config

/** Values the app's logic relies on, in one place. Changing one changes behaviour everywhere it's used. */
object AppConfig {
    // ---------- how the app names itself to servers ----------
    const val USER_AGENT = "${Brand.AGENT}/0.1 (Android)"
    const val LINK_PREVIEW_USER_AGENT = "${Brand.AGENT}/0.1 (Android; link preview)"
    // shortcut: Wikimedia's User-Agent policy wants a contact (site or email) here; add Alo-ha's once it has one.
    const val WIKI_USER_AGENT = "${Brand.AGENT}/0.1 (Android app)"

    // ---------- network ----------
    /** Longest any one request may take. */
    const val REQUEST_TIMEOUT_SECONDS = 30L
    /** Requests at once, and at once to one server (OkHttp's default is 5 per server): feeds ask servers in parallel. */
    const val MAX_REQUESTS = 256
    const val MAX_REQUESTS_PER_SERVER = 32
    /** How long a Nostr relay gets to answer a query, and to accept a published event. */
    const val RELAY_QUERY_TIMEOUT_MS = 12_000L
    const val RELAY_PUBLISH_TIMEOUT_MS = 10_000L
    /** Most of a page read for a link preview, a Wikipedia article, and a feed (RSS or Atom). */
    const val PREVIEW_MAX_BYTES = 512L * 1024
    const val ARTICLE_MAX_BYTES = 3L * 1024 * 1024
    const val FEED_MAX_BYTES = 4L * 1024 * 1024

    /** How often to look for a new version on GitHub. */
    const val UPDATE_CHECK_MS = 24 * 60 * 60_000L

    // ---------- every-server passes (Discover, tags) ----------
    /** Servers asked at once in each wave of the directory. */
    const val SERVER_WAVE = 12
    /** How long one server gets in a wave before it's skipped. */
    const val SERVER_TIMEOUT_MS = 5_000L
    /** How long a server's trending answer is reused. */
    const val TRENDING_CACHE_MS = 5 * 60_000
    /** Trending answers kept before expired ones are dropped. */
    const val TRENDING_KEEP = 600
    /** How long a Hubzilla forum or an ActivityPub outbox item gets to load. */
    const val FORUM_TIMEOUT_MS = 8_000L
    /** How long an Atom entry's author gets to load. */
    const val AUTHOR_TIMEOUT_MS = 5_000L
    /** ActivityPub actors kept in memory. */
    const val ACTORS_KEEP = 500

    // ---------- kept on the device ----------
    /** Post labels and detected languages kept (the most recently used). */
    const val LABELS_KEEP = 20_000
    const val LANGUAGES_KEEP = 20_000
    /** Post texts remembered as having (or not) words to translate. */
    const val WORDS_KEEP = 2_000
    /** Wait after a change before writing labels or languages to disk, and the server-software list. */
    const val SAVE_DELAY_MS = 3_000L
    const val SOFTWARE_SAVE_DELAY_MS = 5_000L

    // ---------- pictures and servers looked up in the background ----------
    /** Pictures downloaded for checking at once, most urgent first. */
    const val PICTURE_DOWNLOADS = 48
    /** The same while the phone is taking it easy ([app.marumaru.platform.shouldEaseOff]), and how far ahead of you posts are checked then. */
    const val PICTURE_DOWNLOADS_EASY = 8
    const val CHECK_AHEAD = 24
    /** How long a picture gets to download for checking. */
    const val PICTURE_TIMEOUT_MS = 3_000L
    /** Servers' software (NodeInfo) looked up at once. */
    const val SOFTWARE_LOOKUPS = 4
}
