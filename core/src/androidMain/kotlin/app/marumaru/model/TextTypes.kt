package app.marumaru.model

import app.marumaru.net.get
import app.marumaru.net.post


/** How a post's [Post.body] is written on its home network. */
enum class TextFormat { Plain, Html, Markdown }

/** A link over [start, end) of the plain text, e.g. a Bluesky facet. */
@kotlinx.serialization.Serializable
data class LinkSpan(val start: Int, val end: Int, val url: String)
