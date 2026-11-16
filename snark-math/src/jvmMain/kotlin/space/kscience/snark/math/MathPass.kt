package space.kscience.snark.math

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.NameToken
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentPass
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity

/**
 * Replaces the formulas of a rendered document with MathML.
 *
 * A formula is an element with the class `math` as Markdown writes it: `span.math-inline` or `div.math-block` with
 * the TeX source as text. Its content becomes a `math` element with the TeX kept in an annotation. All formulas of
 * the document are rendered by one call of the [renderer]; formulas found in the cache are not rendered again.
 *
 * An equation label written as `\tag{${label("equation", "key")}}` is taken out of the TeX: the display formula
 * becomes `div.snark-equation` with the id of the label and the number after the formula, formatted by the rule
 * `numbering.counters.equation.format` of the document metadata (`({n})`).
 *
 * A formula that can't be rendered stays as TeX in `code.math-error` and is reported as `math.render`.
 *
 * @param cacheOf the cache of a document, for example in its package directory; with `null` every formula is
 * rendered
 * @param strict a formula that can't be rendered is an error instead of a warning
 */
public class MathPass(
    private val renderer: MathRenderer,
    private val cacheOf: (ResolvedDocument) -> MathCache?,
    private val strict: Boolean = false,
    override val order: Int = ORDER,
) : DocumentPass {

    /** A pass with one [cache] for every document. */
    public constructor(renderer: MathRenderer, cache: MathCache, strict: Boolean = false, order: Int = ORDER) :
            this(renderer, { cache }, strict, order)

    private class Formula(val element: Element, val source: MathSource, val label: Element?, val fragment: String?)

    override suspend fun apply(document: ResolvedDocument): ResolvedDocument {
        val body = Jsoup.parseBodyFragment(document.bodyHtml)
        body.outputSettings().prettyPrint(false)

        // formulas in document order, each with the fragment of the nearest labelled element before it
        val formulas = mutableListOf<Formula>()
        var fragment: String? = null
        body.body().allElements.forEach { element ->
            document.labels[element.id()]?.let { fragment = it.fragment }
            if (element.hasClass(MATH_CLASS) && element.selectFirst("math, code.$ERROR_CLASS") == null) {
                formulas += formula(element, fragment)
            }
        }
        if (formulas.isEmpty()) return document

        val sources = formulas.map { it.source }
        val results = cacheOf(document)?.let { renderer.render(sources, it) } ?: renderer.render(sources)
        val format = equationFormat(document)
        val diagnostics = mutableListOf<Diagnostic>()
        formulas.zip(results).forEach { (formula, result) ->
            val element = formula.element
            element.empty()
            when (result) {
                is MathResult.Ok -> element.appendChild(mathElement(formula.source, result.mathml))
                is MathResult.Failed -> {
                    element.appendElement("code").addClass(ERROR_CLASS).attr("title", result.message)
                        .text(formula.source.tex)
                    diagnostics += Diagnostic(
                        code = "math.render",
                        severity = if (strict) Severity.ERROR else Severity.WARNING,
                        message = "The formula '${formula.source.tex}' can't be rendered: ${result.message}.",
                        location = formula.fragment?.let { Location(it) },
                        hint = "Correct the TeX of the formula.",
                    )
                }
            }
            formula.label?.let { label -> number(element, label, format) }
        }
        return document.copy(bodyHtml = body.body().html(), diagnostics = document.diagnostics + diagnostics)
    }

    /** The TeX of [element] without the anchor of an equation label and its `\tag{}`. */
    private fun formula(element: Element, fragment: String?): Formula {
        val label = element.selectFirst("a.$LABEL_CLASS")?.also { it.remove() }
        var tex = element.wholeText()
        if (label != null) tex = tex.replace(EMPTY_TAG, "")
        return Formula(element, MathSource(tex.trim(), display = element.hasClass(BLOCK_CLASS)), label, fragment)
    }

    private fun mathElement(source: MathSource, mathml: String): Element {
        val math = Element("math").attr("xmlns", MATHML_NAMESPACE)
            .attr("display", if (source.display) "block" else "inline")
        val semantics = math.appendElement("semantics")
        // presentation MathML is parsed as XML, so that its elements are kept as they are
        val content = Jsoup.parse(mathml, "", Parser.xmlParser()).children()
        if (content.size == 1) semantics.appendChild(content.first()!!) else semantics.appendElement("mrow").appendChildren(content)
        semantics.appendElement("annotation").attr("encoding", "application/x-tex").text(source.tex)
        return math
    }

    /**
     * Gives a labelled display formula the id of [label] and its number. The anchor stays inside the number, so
     * references and the label data attributes are kept; its id moves to the formula.
     */
    private fun number(element: Element, label: Element, format: String) {
        if (!element.hasClass(BLOCK_CLASS)) {
            // an inline formula has no place for a number: the anchor stays after the formula
            element.appendChild(label)
            return
        }
        element.addClass(EQUATION_CLASS).id(label.id())
        label.removeAttr("id").text(format.replace("{n}", label.attr(NUMBER_ATTRIBUTE).ifEmpty { label.text() }))
        element.appendElement("span").addClass(NUMBER_CLASS).appendChild(label)
    }

    /** `numbering.counters.equation.format` over `numbering.default.format` of the document metadata. */
    private fun equationFormat(document: ResolvedDocument): String {
        val numbering = document.meta["numbering"]
        return numbering?.get("counters")?.get(NameToken(EQUATION_COUNTER).asName())?.get("format").string
            ?: numbering?.get("default")?.get("format").string
            ?: "{n}"
    }

    public companion object {
        /** Math is rendered after citations ([order][DocumentPass.order] 100), so it sees the final text. */
        public const val ORDER: Int = 200

        public const val MATHML_NAMESPACE: String = "http://www.w3.org/1998/Math/MathML"

        public const val EQUATION_COUNTER: String = "equation"

        public const val EQUATION_CLASS: String = "snark-equation"

        public const val NUMBER_CLASS: String = "snark-equation-number"

        public const val ERROR_CLASS: String = "math-error"

        private const val MATH_CLASS = "math"
        private const val BLOCK_CLASS = "math-block"
        private const val LABEL_CLASS = "snark-label"
        private const val NUMBER_ATTRIBUTE = "data-snark-number"
        private val EMPTY_TAG = Regex("""\\tag\*?\s*\{\s*}""")
    }
}
