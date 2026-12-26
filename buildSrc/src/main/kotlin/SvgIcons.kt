import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element

/**
 * A fork's own icons, brand/icons/<Name>.svg, as the calls Icons.kt draws with. <Name> is the icon's name in Icons.kt
 * (Home, HomeBold, Heart…). Understands what icon sets use: paths and circles, groups, fills, strokes and opacity.
 * Icons take the theme's color, except a logo (Mark) drawn in more than one: that keeps its own.
 */
object SvgIcons {
    fun kotlin(folder: File, known: Set<String>): String {
        val files = folder.listFiles { f -> f.extension == "svg" }.orEmpty().sortedBy { it.name }
        val wrong = files.map { it.nameWithoutExtension } - known
        check(wrong.isEmpty()) { "brand/icons: no icon is called ${wrong.joinToString()}. The names are in Icons.kt." }
        val cases = files.joinToString("") { f -> "    \"${f.nameWithoutExtension}\" -> ${icon(f)}\n" }
        return """
            |package app.marumaru.ui.theme
            |
            |import androidx.compose.ui.graphics.vector.ImageVector
            |import androidx.compose.ui.graphics.vector.group
            |
            |/** The icons this app replaces, generated from brand/icons. */
            |internal fun brandIcon(name: String): ImageVector? = when (name) {
            |${cases}    else -> null
            |}
            |
            |/** Whether the app's logo has colors of its own. */
            |internal const val markHasColors = ${files.any { it.nameWithoutExtension == "Mark" && inColor(it) }}
            |""".trimMargin()
    }

    private val hex = Regex("""(?:fill|stroke)="#([0-9a-fA-F]{6})"""")
    private fun inColor(f: File) = hex.findAll(f.readText()).map { it.groupValues[1].uppercase() }.toSet().size > 1

    private fun icon(f: File): String {
        val svg = DocumentBuilderFactory.newInstance().apply { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }.newDocumentBuilder().parse(f).documentElement
        val box = svg.getAttribute("viewBox").trim().split(Regex("[ ,]+")).mapNotNull { it.toFloatOrNull() }
        check(box.size == 4 && box[0] == 0f && box[1] == 0f && box[2] == box[3]) { "${f.name}: needs a square viewBox starting at 0 0, like 0 0 24 24." }
        val out = StringBuilder()
        walk(f.name, svg, Style(colors = f.nameWithoutExtension == "Mark" && inColor(f)), out)
        return "drawIcon(\"${f.nameWithoutExtension}\", ${box[2]}f) {\n$out    }"
    }

    private data class Style(val fill: Boolean = true, val stroke: Boolean = false, val width: Float = 1f, val fillAlpha: Float = 1f, val strokeAlpha: Float = 1f, val alpha: Float = 1f, val colors: Boolean = false, val color: String? = null)

    private fun walk(file: String, e: Element, from: Style, out: StringBuilder) {
        fun a(n: String) = e.getAttribute(n).trim().ifEmpty { null }
        val s = Style(
            a("fill")?.let { it != "none" } ?: from.fill, a("stroke")?.let { it != "none" } ?: from.stroke, a("stroke-width")?.toFloat() ?: from.width,
            a("fill-opacity")?.toFloat() ?: from.fillAlpha, a("stroke-opacity")?.toFloat() ?: from.strokeAlpha, from.alpha * (a("opacity")?.toFloat() ?: 1f),
            from.colors, listOfNotNull(a("fill"), a("stroke")).firstOrNull { it.startsWith("#") } ?: from.color,
        )
        val groups = a("transform")?.let { transform(file, it) }.orEmpty()
        groups.forEach { out.append("        group($it) {\n") }
        when (e.tagName) {
            "svg", "g" -> (0 until e.childNodes.length).map { e.childNodes.item(it) }.filterIsInstance<Element>().forEach { walk(file, it, s, out) }
            "path" -> shape(a("d") ?: error("$file: a path without d."), s, out)
            "circle" -> {
                val (x, y, r) = listOf("cx", "cy", "r").map { a(it)?.toFloat() ?: 0f }
                shape("M${x - r} ${y}a$r $r 0 1 0 ${2 * r} 0a$r $r 0 1 0 ${-2 * r} 0Z", s, out)
            }
            "title", "desc", "defs", "metadata" -> {}
            else -> error("$file: <${e.tagName}> isn't supported. Convert it to a path.")
        }
        groups.forEach { _ -> out.append("        }\n") }
    }

    private fun shape(d: String, s: Style, out: StringBuilder) {
        check('"' !in d && '$' !in d)
        val args = listOfNotNull("\"${d.replace(Regex("\\s+"), " ")}\"", "fill = ${s.alpha * s.fillAlpha}f".takeIf { s.fill }, "stroke = ${s.alpha * s.strokeAlpha}f, width = ${s.width}f".takeIf { s.stroke },
            s.color?.takeIf { s.colors && it.length == 7 }?.let { "color = 0xFF${it.drop(1).uppercase()}" })
        out.append("        shape(${args.joinToString()})\n")
    }

    /** Each step as a group's arguments, outermost first. */
    private fun transform(file: String, t: String) = Regex("""(\w+)\(([^)]*)\)""").findAll(t).map { m ->
        val v = m.groupValues[2].trim().split(Regex("[ ,]+")).map { it.toFloat() }
        when (m.groupValues[1]) {
            "translate" -> "translationX = ${v[0]}f, translationY = ${v.getOrElse(1) { 0f }}f"
            "scale" -> "scaleX = ${v[0]}f, scaleY = ${v.getOrElse(1) { v[0] }}f"
            "rotate" -> "rotate = ${v[0]}f, pivotX = ${v.getOrElse(1) { 0f }}f, pivotY = ${v.getOrElse(2) { 0f }}f"
            else -> error("$file: transform ${m.groupValues[1]} isn't supported.")
        }
    }.toList()
}
