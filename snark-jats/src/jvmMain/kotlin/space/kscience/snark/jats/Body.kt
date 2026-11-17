package space.kscience.snark.jats

import org.jsoup.nodes.Comment
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity
import java.util.IdentityHashMap

// LLM generated code: block elements of the JATS body (R0-09 T3)

/** Code of a diagnostic for an HTML element that has no JATS rule; its text is kept. */
public const val JATS_UNMAPPED_CODE: String = "jats.unmapped"

private val HEADINGS = setOf("h1", "h2", "h3", "h4", "h5", "h6")

/** Elements that are only containers: their content is converted, they leave no element of their own. */
private val TRANSPARENT_BLOCKS = setOf("div", "section", "article", "main")

/** Behaviour and presentation, not text of the article. */
private val SKIPPED = setOf("script", "style", "template", "noscript")

/** The source of a diagram is in the package; the figure shows its picture. */
private const val DIAGRAM_SOURCE_CLASS = "snark-diagram-source"

/** HTML elements that stand inside a line of text. */
private val INLINE = setOf(
    "a", "abbr", "b", "br", "button", "cite", "code", "data", "dfn", "em", "i", "img", "input", "kbd", "label", "mark",
    "q", "s", "samp", "select", "small", "span", "strong", "sub", "sup", "time", "u", "var",
)

/** Inline HTML elements with a JATS element of the same meaning. */
private val INLINE_FORMATS = mapOf(
    "em" to "italic", "i" to "italic", "strong" to "bold", "b" to "bold", "code" to "monospace",
    "sub" to "sub", "sup" to "sup",
)

private val EXTERNAL_LINK = Regex("""^(https?:|ftp:|mailto:|//)""", RegexOption.IGNORE_CASE)

internal val WHITESPACE = Regex("""\s+""")

/** The fragment of each element: the fragment of the nearest labelled element at or before it. */
internal fun JatsContext.fragmentsOfElements(): Map<Element, String> {
    val result = IdentityHashMap<Element, String>()
    var fragment: String? = null
    document.body.allElements.forEach { element ->
        document.labels[element.id()]?.let { fragment = it.fragment }
        fragment?.let { result[element] = it }
    }
    return result
}

internal fun JatsContext.unmapped(element: Element) {
    val snippet = element.outerHtml().replace(WHITESPACE, " ").let { if (it.length > 80) it.take(80) + "…" else it }
    diagnostics += Diagnostic(
        JATS_UNMAPPED_CODE, Severity.WARNING,
        "HTML element <${element.normalName()}> has no JATS rule; its text is kept: $snippet",
        (fragments[element] ?: fallbackFragment)?.let { Location(it) },
        hint = "Write the content with Markdown or the SNARK functions, or report the element to be mapped.",
    )
}

internal fun Node.isSkipped(): Boolean =
    this is Comment || this is Element && (normalName() in SKIPPED || hasAttr("hidden") || hasClass(DIAGRAM_SOURCE_CLASS))

private fun Node.isInline(): Boolean = this is TextNode || this is Element && normalName() in INLINE

/** Removes the space at the start and the end of the content of [element]. */
internal fun XmlElement.trimEdges() {
    (children.firstOrNull() as? XmlText)?.let { children[0] = XmlText(it.text.trimStart()) }
    (children.lastOrNull() as? XmlText)?.let { children[children.lastIndex] = XmlText(it.text.trimEnd()) }
    children.removeAll { it is XmlText && it.text.isEmpty() }
}

/** Appends a `p` with the inline [nodes], unless they have no text. */
internal fun JatsContext.paragraph(nodes: List<Node>, into: XmlElement, name: String = "p") {
    val paragraph = XmlElement(name).apply { inline(nodes, this) }
    paragraph.trimEdges()
    if (paragraph.children.isNotEmpty()) into.children += paragraph
}

/** Converts inline [nodes] into the content of [into]. */
internal fun JatsContext.inline(nodes: List<Node>, into: XmlElement) {
    nodes.filterNot { it.isSkipped() }.forEach { node ->
        when (node) {
            is TextNode -> into.text(node.wholeText.replace(WHITESPACE, " "))
            is Element -> {
                val name = node.normalName()
                val format = INLINE_FORMATS[name]
                when {
                    format != null -> into.element(format) { inline(node.childNodes(), this) }
                    node.isFormula() -> inlineFormula(node, into)
                    name == "span" -> inline(node.childNodes(), into)
                    name == "br" -> into.text("\n")
                    name == "a" && EXTERNAL_LINK.containsMatchIn(node.attr("href")) -> into.element(
                        "ext-link", "ext-link-type" to "uri", "xlink:href" to node.attr("href"),
                    ) { inline(node.childNodes(), this) }

                    name == "a" && (node.hasClass(REF_CLASS) || node.hasClass(CITE_REF_CLASS)) -> xref(node, into)
                    // the anchor of a label stands for the number; the object itself has the id
                    name == "a" && node.hasClass(LABEL_CLASS) -> into.text(node.text())
                    name == "img" -> into.element("inline-graphic", "xlink:href" to graphicHref(node))

                    else -> {
                        unmapped(node)
                        into.text(node.text())
                    }
                }
            }
        }
    }
}

/**
 * Converts [nodes] into blocks of [into]: block elements by their rules, and each run of inline content between
 * them into a `p`.
 */
internal fun JatsContext.blocks(nodes: List<Node>, into: XmlElement) {
    val run = mutableListOf<Node>()
    fun flush() {
        paragraph(run, into)
        run.clear()
    }
    nodes.filterNot { it.isSkipped() || it in referenceLists }.forEach { node ->
        if (node.isInline()) run += node else {
            flush()
            (node as? Element)?.let { block(it, into) }
        }
    }
    flush()
}

internal fun JatsContext.block(element: Element, into: XmlElement) {
    if (element.isDisplayFormula()) return displayFormula(element, into)
    when (val name = element.normalName()) {
        "p" -> statementLabel(element)?.let { statement(it, element, emptyList(), into) }
            ?: paragraph(element.childNodes(), into)

        "figure" -> figure(element, into)
        "table" -> into.element("table-wrap") { children += table(element) }
        "pre" -> pre(element, into)
        "ul", "ol" -> into.element("list", "list-type" to if (name == "ul") "bullet" else "order") {
            element.children().forEach { item ->
                if (item.normalName() == "li") element("list-item") { blocks(item.childNodes(), this) }
                else element("list-item") { block(item, this) }
            }
        }

        "blockquote" -> into.element("disp-quote") { blocks(element.childNodes(), this) }
        in TRANSPARENT_BLOCKS -> {
            // a container that opens with a labelled paragraph is the statement of that label
            val first = element.children().firstOrNull()
            val label = first?.takeIf { it.normalName() == "p" }?.let { statementLabel(it) }
            if (label != null) statement(label, first, element.childNodes().dropWhile { it !== first }.drop(1), into)
            else blocks(element.childNodes(), into)
        }
        else -> {
            unmapped(element)
            element.text().takeIf { it.isNotBlank() }?.let { into.text("p", it) }
        }
    }
}

/**
 * A section of a heading: the `id` and `label` of its section label, if it has one, and the heading text as the
 * title.
 */
private fun JatsContext.section(heading: Element): XmlElement {
    val anchor = heading.selectFirst("a.snark-section[id]")
    val label = anchor?.let { document.labels[it.id()] }
    return XmlElement("sec", listOfNotNull(label?.let { "id" to it.key })).apply {
        label?.let { text("label", it.number) }
        paragraph(heading.childNodes().filterNot { it === anchor }, this, "title")
    }
}

/**
 * The `body` of the article: the headings of the top level of the document open sections, nested by their level;
 * the content before the first heading stands in the body itself. Null if the document has no content.
 */
internal fun JatsContext.body(): XmlElement? {
    val body = XmlElement("body")
    val sections = ArrayDeque<Pair<Int, XmlElement>>()
    val run = mutableListOf<Node>()
    fun flush() {
        blocks(run, sections.lastOrNull()?.second ?: body)
        run.clear()
    }
    document.body.childNodes().forEach { node ->
        if (node === referenceHeading) return@forEach
        if (node is Element && node.normalName() in HEADINGS && !node.isSkipped()) {
            flush()
            val level = node.normalName().drop(1).toInt()
            while (sections.isNotEmpty() && sections.last().first >= level) sections.removeLast()
            val section = section(node)
            (sections.lastOrNull()?.second ?: body).children += section
            sections.addLast(level to section)
        } else run += node
    }
    flush()
    return body.takeIf { it.children.isNotEmpty() }
}
