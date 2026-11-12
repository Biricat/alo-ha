package app.marumaru

enum class TextFormat { Plain, Html, Markdown }

/** A link over [start, end) of the plain text, e.g. a Bluesky facet. */
@kotlinx.serialization.Serializable
data class LinkSpan(val start: Int, val end: Int, val url: String)

/** A browsable feed-like thing: Bluesky custom feed, Misskey channel, Lemmy community, PeerTube channel. */
data class Showcase(
    val network: Network,
    val kind: String, // "feed", "channel", "community" — same kinds Feeds.fetch understands
    val param: String,
    val host: String,
    val title: String,
    val subtitle: String,
    val image: String?,
    val name: String = "", // Lemmy community name@host, used to find it on your own server when pinning
    /** A group that has to accept you before you're in. */
    val locked: Boolean = false,
)

/** How many characters a person sees in [text] (emoji and accented letters count once): Bluesky's limit counts these. */
expect fun graphemes(text: String): Int
