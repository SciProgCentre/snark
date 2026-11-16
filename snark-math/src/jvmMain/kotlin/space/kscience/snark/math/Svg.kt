package space.kscience.snark.math

import org.jsoup.Jsoup
import org.jsoup.nodes.DataNode
import org.jsoup.nodes.Document
import org.jsoup.nodes.TextNode
import org.jsoup.parser.Parser

/** Attributes that hold a list of ids, not `#id` references. */
private val ID_LIST_ATTRIBUTES = setOf("aria-labelledby", "aria-describedby")

/**
 * Makes an SVG file the same for the same drawing: the id of the root element becomes [rootId], every other id
 * becomes `<rootId>-<n>` numbered in document order, and the references to them are changed accordingly — `#id` in
 * attributes (`href`, `url(#id)`) and in style sheets, and the id lists of `aria-labelledby` and `aria-describedby`.
 *
 * Tools like Mermaid put random or time-based parts into ids, so without it a new build gives a different file.
 */
public fun normalizeSvg(svg: String, rootId: String): String {
    val document = Jsoup.parse(svg, "", Parser.xmlParser())
    document.outputSettings().prettyPrint(false).syntax(Document.OutputSettings.Syntax.xml)
    val root = document.selectFirst("svg") ?: return svg

    val ids = LinkedHashMap<String, String>()
    root.id().takeIf { it.isNotEmpty() }?.let { ids[it] = rootId }
    var number = 0
    document.allElements.forEach { element ->
        val id = element.attr("id")
        if (id.isNotEmpty() && id !in ids) ids[id] = "$rootId-${++number}"
    }
    root.attr("id", rootId)
    if (ids.isEmpty()) return document.outerHtml()

    // `#` and a known id that does not go on (ids may hold `.` as in `clip-0.81`); the longest id wins
    val reference = Regex(
        ids.keys.sortedByDescending { it.length }.joinToString("|", prefix = "#(", postfix = ")(?![\\w.-])") {
            Regex.escape(it)
        }
    )

    fun references(text: String): String = reference.replace(text) { match -> "#" + ids.getValue(match.groupValues[1]) }

    document.allElements.forEach { element ->
        element.attributes().forEach { attribute ->
            attribute.setValue(
                when (attribute.key) {
                    "id" -> ids[attribute.value] ?: attribute.value
                    in ID_LIST_ATTRIBUTES -> attribute.value.split(' ').joinToString(" ") { ids[it] ?: it }
                    else -> references(attribute.value)
                }
            )
        }
        if (element.normalName() == "style") element.childNodes().forEach { node ->
            when (node) {
                is TextNode -> node.text(references(node.wholeText))
                is DataNode -> node.setWholeData(references(node.wholeData))
            }
        }
    }
    return document.outerHtml()
}
