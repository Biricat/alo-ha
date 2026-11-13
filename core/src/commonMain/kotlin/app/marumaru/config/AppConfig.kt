package app.marumaru

/** App-wide values in one place. Each network's own servers and limits live in its folder under networks/. */
object AppConfig {
    // ---------- network ----------
    const val USER_AGENT = "MaruMaru/0.1"
    /** Wikimedia asks every client to name itself (User-Agent policy). shortcut: add a contact once the app has a site. */
    const val WIKI_USER_AGENT = "MaruMaru/0.1"
    const val REQUEST_TIMEOUT_MS = 30_000L
    /** Picture descriptions can take a while, especially with thinking on. */
    const val AI_TIMEOUT_MS = 120_000L
    const val LINK_PREVIEW_MAX_BYTES = 512L * 1024
    const val ARTICLE_MAX_BYTES = 3L * 1024 * 1024
    const val WEB_FEED_MAX_BYTES = 4L * 1024 * 1024

    // ---------- every server (Discover, tags, custom feeds) ----------
    /** A server slower than this is skipped, so it holds nothing up. */
    const val SERVER_TIMEOUT_MS = 5_000L
    /** Servers asked at once in each wave past yours and the big ones. */
    const val SERVER_WAVE = 12
    /** How long a server's trending posts are reused before asking again. */
    const val TRENDING_CACHE_MS = 5 * 60_000L
    /** Popular posts kept on a Discover page; with every server answering there would otherwise be thousands. */
    const val DISCOVER_MAX_POSTS = 150
    /** Pages of each block or mute list read from an account (thousands of entries). */
    const val ACCOUNT_SYNC_PAGES = 25

    // ---------- push ----------
    /**
     * The iOS push relay (relay/, a Cloudflare Worker); empty until it's deployed, and iPhones keep timed checks.
     * shortcut: set to the deployed worker's address (https://marumaru-push.<account>.workers.dev) once it's up.
     */
    const val PUSH_RELAY = ""

    // ---------- kept on the device ----------
    const val FEED_KEEP = 500
    const val LOOSE_POST_DAYS = 7
    const val LABELS_KEEP = 20_000
    const val TRANSLATIONS_KEEP = 10_000
    const val SEEN_KEEP = 50_000
    const val VIDEO_PROGRESS_KEEP = 300
    const val IMAGE_CACHE_BYTES = 512L * 1024 * 1024
}
