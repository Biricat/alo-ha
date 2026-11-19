package app.marumaru.platform

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader

actual fun xmlPull(xml: String): XmlPull {
    val p = Xml.newPullParser().apply { setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false); setInput(StringReader(xml)) }
    return object : XmlPull {
        override val eventType get() = p.eventType
        override val name: String? get() = p.name
        override fun getAttributeValue(namespace: String?, name: String): String? = p.getAttributeValue(namespace, name)
        override fun nextText(): String = p.nextText()
        override fun next(): Int = p.next()
    }
}
