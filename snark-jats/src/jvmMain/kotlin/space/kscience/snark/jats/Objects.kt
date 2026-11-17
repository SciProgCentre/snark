package space.kscience.snark.jats

import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Label
import space.kscience.snark.html.document.Severity

// LLM generated code: labelled objects and references of the JATS body (R0-09 T4)

/** Code of a diagnostic for a reference whose target is not in the JATS article; its text is kept. */
public const val JATS_XREF_CODE: String = "jats.xref.unresolved"

internal const val LABEL_CLASS = "snark-label"
internal const val REF_CLASS = "snark-ref"
internal const val CITE_REF_CLASS = "snark-cite-ref"

/** A figure that shows a static view next to an interactive one is written with the static view only. */
private const val STATIC_VIEW_CLASS = "figure-static"
private const val INTERACTIVE_VIEW_CLASS = "figure-interactive"

private val TABLE_PARTS = setOf("thead", "tbody", "tfoot", "tr", "colgroup", "col")

/**
 * The object that [label] numbers: `ResolvedDocument.ownerOf`, except that a paragraph of a figure caption
 * (`figcaption > p`, a caption written in Markdown) stands for its figure.
 */
private fun JatsContext.objectOf(label: Label): Element? {
    val owner = document.ownerOf(label) ?: return null
    if (owner.normalName() != "p") return owner
    return owner.parents().firstOrNull { it.normalName() == "figcaption" }?.parent()?.takeIf { it.normalName() == "figure" } ?: owner
}

/** The label of [element] if [element] is the object the label numbers. */
private fun JatsContext.objectLabel(element: Element): Label? =
    element.select("a.$LABEL_CLASS[id]").firstNotNullOfOrNull { anchor ->
        document.labels[anchor.id()]?.takeIf { objectOf(it) === element }
    }

/** The JATS element of a figure: `table-wrap` for a table, `boxed-text` for a listing, `fig` otherwise. */
private fun figureKind(figure: Element, label: Label?): String = when {
    label?.counter == "table" -> "table-wrap"
    label?.counter == "listing" -> "boxed-text"
    label != null -> "fig"
    figure.selectFirst("img") == null && figure.selectFirst("table") != null -> "table-wrap"
    figure.selectFirst("img") == null && figure.selectFirst("pre") != null -> "boxed-text"
    else -> "fig"
}

/** The label of a paragraph that is a statement: a definition, a proposition or another numbered paragraph. */
internal fun JatsContext.statementLabel(paragraph: Element): Label? = objectLabel(paragraph)

/**
 * A copy of [element] without the visible caption of [label]: the bold text that holds its anchor
 * (`**Figure 1.**`), or the anchor alone. The JATS `label` holds the number instead.
 */
private fun withoutCaptionLabel(element: Element, label: Label?): Element {
    val copy = element.clone()
    val anchor = label?.let { copy.getElementById(it.key) } ?: return copy
    (anchor.parents().takeWhile { it !== copy }.lastOrNull { it.normalName() in setOf("strong", "b") } ?: anchor).remove()
    return copy
}

/** Converts a copy of an object; its elements have no fragment of their own, so the label's fragment is used. */
private fun <T> JatsContext.inCopyOf(label: Label?, block: () -> T): T {
    val previous = fallbackFragment
    fallbackFragment = label?.fragment ?: previous
    try {
        return block()
    } finally {
        fallbackFragment = previous
    }
}

private val TITLE = Regex("""^\s*\(([^()]+)\)\s*[.:]?\s*""")

/**
 * A `statement` with the content of the labelled [paragraph] and the [rest] of its container. A title in
 * parentheses right after the label, `**Definition 1** (Content tree).`, becomes the `title`.
 */
internal fun JatsContext.statement(label: Label, paragraph: Element, rest: List<Node>, into: XmlElement) {
    into.element("statement", "id" to label.key, "content-type" to label.counter) {
        text("label", label.number)
        inCopyOf(label) {
            val copy = withoutCaptionLabel(paragraph, label)
            val first = copy.childNodes().firstOrNull { it !is TextNode || !it.isBlank }
            val title = (first as? TextNode)?.let { TITLE.find(it.wholeText) }
            if (title != null) {
                text("title", title.groupValues[1].trim())
                first.text(first.wholeText.substring(title.range.last + 1))
            }
            paragraph(copy.childNodes(), this)
        }
        blocks(rest, this)
    }
}

internal fun JatsContext.graphicHref(image: Element): String = options.graphicBase + image.attr("src")

private fun XmlElement.graphic(context: JatsContext, image: Element) {
    element("graphic", "xlink:href" to context.graphicHref(image)) {
        image.attr("alt").takeIf { it.isNotBlank() }?.let { text("alt-text", it) }
    }
}

/** The content of a figure: its pictures and text, without the caption, the diagram source and an interactive view. */
private fun JatsContext.figureContent(element: Element, into: XmlElement, staticView: Boolean) {
    element.childNodes().filterNot { it.isSkipped() }.forEach { node ->
        when {
            node is TextNode -> paragraph(listOf(node), into)
            node !is Element -> {}
            node.normalName() == "figcaption" -> {}
            staticView && node.hasClass(INTERACTIVE_VIEW_CLASS) -> {}
            node.normalName() == "img" -> into.graphic(this, node)
            node.normalName() in setOf("div", "span", "figure") && objectLabel(node) == null ->
                figureContent(node, into, staticView)

            else -> block(node, into)
        }
    }
}

/** A `fig`, `table-wrap` or `boxed-text` with the `id` and number of its label, its caption and its content. */
internal fun JatsContext.figure(element: Element, into: XmlElement) {
    val label = objectLabel(element)
    val kind = figureKind(element, label)
    into.element(kind, "id" to label?.key) {
        label?.let { text("label", it.number) }
        element.children().firstOrNull { it.normalName() == "figcaption" }?.let { caption ->
            val content = XmlElement("caption")
            inCopyOf(label) { blocks(withoutCaptionLabel(caption, label).childNodes(), content) }
            if (content.children.isNotEmpty()) children += content
        }
        when (kind) {
            "table-wrap" -> {
                val foot = XmlElement("table-wrap-foot")
                element.children().filterNot { it.isSkipped() || it.normalName() == "figcaption" }.forEach { part ->
                    if (part.normalName() == "table") children += table(part) else blocks(listOf(part), foot)
                }
                if (foot.children.isNotEmpty()) children += foot
            }

            "boxed-text" -> blocks(element.childNodes().filterNot { it is Element && it.normalName() == "figcaption" }, this)
            else -> figureContent(element, this, element.selectFirst(".$STATIC_VIEW_CLASS") != null)
        }
    }
}

/** A table in the XHTML table model of JATS; the content of a cell is inline, its paragraphs are joined. */
internal fun JatsContext.table(element: Element): XmlElement = XmlElement("table").apply {
    fun rows(source: Element, into: XmlElement) {
        source.children().filterNot { it.isSkipped() }.forEach { part ->
            when (val name = part.normalName()) {
                in TABLE_PARTS -> into.element(name, "span" to part.attr("span").ifEmpty { null }) { rows(part, this) }
                "th", "td" -> into.element(
                    name,
                    "colspan" to part.attr("colspan").ifEmpty { null },
                    "rowspan" to part.attr("rowspan").ifEmpty { null },
                ) {
                    inline(part.childNodes().flatMap { if (it is Element && it.normalName() == "p") it.childNodes() else listOf(it) }, this)
                    trimEdges()
                }

                else -> {
                    unmapped(part)
                }
            }
        }
    }
    rows(element, this)
}

/** `pre > code` is `code` with its language; other preformatted text is `preformat`; a labelled one is boxed. */
internal fun JatsContext.pre(element: Element, into: XmlElement) {
    val code = element.children().singleOrNull()?.takeIf { it.normalName() == "code" }
    val language = code?.classNames()?.firstOrNull { it.startsWith("language-") }?.removePrefix("language-")
    val text = (code ?: element).wholeText().removeSuffix("\n")
    val content = XmlElement(if (code != null) "code" else "preformat", listOfNotNull(language?.let { "language" to it }))
        .apply { text(text) }
    val label = objectLabel(element)
    if (label == null) into.children += content else into.element("boxed-text", "id" to label.key) {
        text("label", label.number)
        children += content
    }
}

/** The `ref-type` of a reference to [label], by the JATS element its object is written as. */
private fun JatsContext.refType(label: Label): String {
    val owner = objectOf(label) ?: return "other"
    return when (owner.normalName()) {
        "figure" -> when (figureKind(owner, label)) {
            "table-wrap" -> "table"
            "fig" -> "fig"
            else -> "other"
        }

        "table" -> "table"
        "h1", "h2", "h3", "h4", "h5", "h6" -> "sec"
        "li" -> "bibr"
        "p" -> "statement"
        else -> if (owner.hasClass("math-block")) "disp-formula" else "other"
    }
}

/** A reference of SNARK: `a.snark-ref` to a label, `a.snark-cite-ref` to an entry of the reference list. */
internal fun JatsContext.xref(anchor: Element, into: XmlElement) {
    val key = anchor.attr("href").removePrefix("#")
    val type = if (anchor.hasClass(CITE_REF_CLASS)) "bibr" else document.labels[key]?.let { refType(it) } ?: "other"
    into.element("xref", "ref-type" to type, "rid" to key) { inline(anchor.childNodes(), this) }
}

private fun XmlElement.ids(): Set<String> =
    (attributes.filter { it.first == "id" }.map { it.second } +
            children.filterIsInstance<XmlElement>().flatMap { it.ids() }).toSet()

/**
 * Replaces each `xref` whose target is not in [root] by its text: the target was not written (an unknown label,
 * or an object without a JATS rule), and JATS allows no reference to a missing id.
 */
internal fun JatsContext.resolveReferences(root: XmlElement) {
    val ids = root.ids()
    fun visit(element: XmlElement) {
        element.children.forEachIndexed { index, child ->
            if (child !is XmlElement) return@forEachIndexed
            val rid = child.attributes.firstOrNull { it.first == "rid" }?.second
            if (child.name == "xref" && rid != null && rid.split(' ').any { it !in ids }) {
                diagnostics += Diagnostic(
                    JATS_XREF_CODE, Severity.WARNING,
                    "The reference to '$rid' has no target in the JATS article; its text is kept.",
                    document.labels[rid]?.fragment?.let { space.kscience.snark.html.document.Location(it) },
                    hint = "Check that the label exists and its object is written to JATS.",
                )
                element.children[index] = XmlText(child.textContent())
            } else visit(child)
        }
    }
    visit(root)
}

private fun XmlElement.textContent(): String = children.joinToString("") {
    when (it) {
        is XmlText -> it.text
        is XmlElement -> it.textContent()
    }
}
