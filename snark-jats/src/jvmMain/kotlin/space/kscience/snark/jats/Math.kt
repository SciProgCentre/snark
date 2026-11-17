package space.kscience.snark.jats

import org.jsoup.nodes.Element
import org.jsoup.nodes.TextNode
import space.kscience.snark.html.document.Label

// LLM generated code: formulas of the JATS body (R0-09 T5)

internal const val MATH_CLASS = "math"
private const val BLOCK_CLASS = "math-block"
private const val EQUATION_NUMBER_CLASS = "snark-equation-number"
private const val MATH_ERROR_CLASS = "math-error"

/** MathML token elements: their text is content, so a space in them is kept. */
private val TOKENS = setOf("mi", "mn", "mo", "mtext", "ms", "annotation")

private val EMPTY_TAG = Regex("""\\tag\*?\s*\{\s*}""")

internal fun Element.isFormula(): Boolean = hasClass(MATH_CLASS)

internal fun Element.isDisplayFormula(): Boolean = hasClass(MATH_CLASS) && hasClass(BLOCK_CLASS)

/** A MathML element of HTML as an `mml:` element; the namespace is declared on the article. */
private fun mathml(element: Element): XmlElement = XmlElement(
    "mml:" + element.normalName(),
    element.attributes().filter { it.key != "xmlns" }.map { it.key to it.value },
).apply {
    val token = element.normalName() in TOKENS
    element.childNodes().forEach { node ->
        when (node) {
            is TextNode -> if (token || !node.isBlank) text(node.wholeText)
            is Element -> children += mathml(node)
        }
    }
}

/**
 * The content of a formula: its MathML (with the TeX annotation `MathPass` writes), or the TeX in `tex-math` when
 * it was not rendered (no math pass, or `code.math-error`). The anchor of a label is not a part of the formula.
 */
private fun formulaContent(formula: Element): XmlElement {
    formula.selectFirst("math")?.let { return mathml(it) }
    val tex = formula.selectFirst("code.$MATH_ERROR_CLASS")?.wholeText() ?: formula.clone().apply {
        select("a.$LABEL_CLASS").remove()
    }.wholeText().replace(EMPTY_TAG, "")
    return XmlElement("tex-math").apply { text(tex.trim()) }
}

/** An inline formula; the anchor of a label after it (an inline formula has no number) stays as its text. */
internal fun JatsContext.inlineFormula(formula: Element, into: XmlElement) {
    into.element("inline-formula") { children += formulaContent(formula) }
    formula.select("a.$LABEL_CLASS").forEach { into.text(it.text()) }
}

/**
 * A display formula: `disp-formula` with the `id` and the number of its label, if it has one, and its MathML. The
 * visible number (`span.snark-equation-number`) is the `label`.
 */
internal fun JatsContext.displayFormula(formula: Element, into: XmlElement) {
    val label: Label? = document.labels[formula.id()]
        ?: formula.select("a.$LABEL_CLASS[id]").firstNotNullOfOrNull { document.labels[it.id()] }
    into.element("disp-formula", "id" to label?.key) {
        label?.let { text("label", it.number) }
        children += formulaContent(formula.clone().apply { select(".$EQUATION_NUMBER_CLASS").remove() })
    }
}
