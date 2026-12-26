package app.marumaru.platform

/** The part of XmlPullParser the feed reader uses (namespaces not processed: names keep their prefix). */
interface XmlPull {
    val eventType: Int
    val name: String?
    fun getAttributeValue(namespace: String?, name: String): String?
    /** The text of the element just opened; fails when it holds other elements. */
    fun nextText(): String
    fun next(): Int

    companion object {
        // XmlPullParser's values.
        const val END_DOCUMENT = 1
        const val START_TAG = 2
        const val END_TAG = 3
        const val TEXT = 4
    }
}

expect fun xmlPull(xml: String): XmlPull
