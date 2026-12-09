package space.kscience.snark.html.document

import kotlinx.html.div
import kotlinx.html.stream.createHTML
import kotlinx.serialization.json.JsonObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Comment
import org.jsoup.nodes.Element
import space.kscience.dataforge.context.gather
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.branch
import space.kscience.dataforge.data.forEach
import space.kscience.dataforge.io.Binary
import space.kscience.dataforge.meta.Laminate
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.misc.DfType
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.isEmpty
import space.kscience.dataforge.workspace.filterByType
import space.kscience.snark.TextProcessor
import space.kscience.snark.html.PageContextWithData
import space.kscience.snark.html.WebPageTextProcessor
import space.kscience.snark.html.fragment
import space.kscience.snark.html.postprocess
import space.kscience.snark.html.toWebPath

/**
 * Labelled items of a document by key, in document order.
 */
public class LabelIndex(public val labels: Map<String, Label>) {

    public operator fun get(key: String): Label? = labels[key]

    /** Labels numbered by [counter] (`figure`, `section[2]`), in document order. */
    public fun byCounter(counter: String): List<Label> = labels.values.filter { it.counter == counter }
}

/**
 * A use of `${ref("key")}`.
 *
 * @param fragment data name of the fragment that contains the reference
 */
public data class ReferenceUse(val key: String, val fragment: String)

/**
 * An entry of the reference list of a document.
 *
 * @param key citation key of the source
 * @param number number of the entry for a numeric citation style, from 1; null for other styles
 * @param html the formatted entry, without the number
 * @param item the source as a CSL-JSON item: structured data for other formats and checks
 */
public data class BibliographyEntry(
    val key: String,
    val number: Int?,
    val html: String,
    val item: JsonObject,
)

/**
 * A rendered document: the single source for the site page and other output formats.
 *
 * @param meta effective document metadata
 * @param bodyHtml HTML of the document body with numbers and references filled in; no `<html>`, `<head>` or title
 * @param references every `${ref()}` of the document, in document order
 * @param assets files of the document directory by relative path (`figures/plot.png`), sorted by path
 * @param bibliography the reference list in the order it is shown; filled by a citation pass, otherwise empty
 */
public class ResolvedDocument(
    public val descriptor: DocumentDescriptor,
    public val meta: Meta,
    public val bodyHtml: String,
    public val labels: LabelIndex,
    public val references: List<ReferenceUse>,
    public val assets: Map<String, Data<Binary>>,
    public val diagnostics: List<Diagnostic>,
    public val bibliography: List<BibliographyEntry> = emptyList(),
) {
    /** A copy with some parts replaced; used by [DocumentPass] implementations. */
    public fun copy(
        descriptor: DocumentDescriptor = this.descriptor,
        meta: Meta = this.meta,
        bodyHtml: String = this.bodyHtml,
        labels: LabelIndex = this.labels,
        references: List<ReferenceUse> = this.references,
        assets: Map<String, Data<Binary>> = this.assets,
        diagnostics: List<Diagnostic> = this.diagnostics,
        bibliography: List<BibliographyEntry> = this.bibliography,
    ): ResolvedDocument =
        ResolvedDocument(descriptor, meta, bodyHtml, labels, references, assets, diagnostics, bibliography)

    /** Diagnostics of severity [Severity.ERROR]. */
    public val errors: List<Diagnostic> get() = diagnostics.filter { it.severity == Severity.ERROR }

    /**
     * Returns this document if it has no errors, otherwise fails with a [DocumentErrorsException] that lists them.
     * A build calls it to stop on a document that must not be published.
     */
    public fun requireNoErrors(): ResolvedDocument = if (errors.isEmpty()) this else throw DocumentErrorsException(errors)

    /**
     * [bodyHtml] parsed with jsoup. It is parsed once and shared: clone an element before changing it.
     */
    public val body: Element by lazy { Jsoup.parseBodyFragment(bodyHtml).body() }

    /**
     * The rendered HTML of the data fragment [name]: what [renderDocument] put between the comments
     * `<!--snark-fragment:name-->` and `<!--/snark-fragment:name-->` of the body; null if the body has no such
     * fragment.
     */
    public fun fragmentHtml(name: String): String? {
        val nodes = body.childNodes()
        val start = nodes.indexOfFirst { it is Comment && it.data == FRAGMENT_MARKER + name }
        if (start < 0) return null
        val end = nodes.drop(start + 1).indexOfFirst { it is Comment && it.data == FRAGMENT_END_MARKER + name }
        val inside = if (end < 0) nodes.drop(start + 1) else nodes.subList(start + 1, start + 1 + end)
        return inside.joinToString("") { it.outerHtml() }
    }

    /**
     * The element that a label numbers: the element with the key of the label or its nearest ancestor that is a `figure`, `table`, `pre`,
     * display formula (`.math-block`), heading, `li` (for the `reference` counter) or `p` (for other counters).
     * A paragraph of a figure caption (`figcaption > p`, a caption written in Markdown) is not an owner: the label
     * numbers its figure.
     *
     * Returns null if the label is not in the body or has no such ancestor.
     */
    public fun ownerOf(label: Label): Element? = body.getElementById(label.key)?.let { listOf(it) + it.parents() }?.firstOrNull { element ->
        when (element.normalName()) {
            "figure", "table", "pre", "h1", "h2", "h3", "h4", "h5", "h6" -> true
            "li" -> label.counter == REFERENCE_COUNTER
            "p" -> label.counter != REFERENCE_COUNTER && element.closest("figcaption") == null
            else -> element.hasClass("math-block")
        }
    }

    private companion object {
        const val REFERENCE_COUNTER = "reference"
    }
}

/**
 * A transformation of a rendered document after numbering: math, citations, diagrams.
 *
 * A pass is given in [RenderOptions.passes] or provided by a context plugin as content of type [DF_TYPE].
 */
@DfType(DocumentPass.DF_TYPE)
public interface DocumentPass {
    /** Passes are applied in ascending order. */
    public val order: Int

    public suspend fun apply(document: ResolvedDocument): ResolvedDocument

    public companion object {
        public const val DF_TYPE: String = "snark.documentPass"
    }
}

/**
 * A document has diagnostics of severity [Severity.ERROR]. The message lists them with their fragments.
 */
public class DocumentErrorsException(public val errors: List<Diagnostic>) : RuntimeException(
    errors.joinToString(separator = "\n", prefix = "The document has ${errors.size} error(s):\n") { error ->
        "  [${error.code}] ${error.message}" + (error.location?.let { " (fragment '${it.fragment}')" } ?: "")
    }
)

/** Text of the HTML comment before the output of a data fragment in the body, followed by its data name. */
public const val FRAGMENT_MARKER: String = "snark-fragment:"

/** Text of the HTML comment after the output of a data fragment, followed by its data name. */
public const val FRAGMENT_END_MARKER: String = "/snark-fragment:"

/**
 * @param strict a reference to an unknown label is an error instead of a warning; used by builds and checks,
 * while a site is rendered without it
 * @param passes passes applied in addition to the passes found in the context
 * @param meta metadata under the document and page metadata: the layers of a package, a journal profile and
 * defaults. Captions take counter rules (`numbering`) and `language` from it, and it is part of
 * [ResolvedDocument.meta]; templates do not see it as `documentMeta`
 */
public class RenderOptions(
    public val strict: Boolean = false,
    public val passes: List<DocumentPass> = emptyList(),
    public val meta: Meta = Meta.EMPTY,
)

/**
 * Renders a document once. Does not register pages or static files.
 *
 * After numbering, the passes from the context and from [options] are applied in the order of [DocumentPass.order].
 * Links are resolved by the page in the context, so the same document can be rendered for different site topologies.
 *
 * @param dataName name of the document directory in the page data
 * @param documentBlock adds fragments after the fragments of the [descriptor]
 */
context(page: PageContextWithData)
public suspend fun renderDocument(
    dataName: Name,
    descriptor: DocumentDescriptor,
    options: RenderOptions = RenderOptions(),
    documentBlock: DocumentBuilder.() -> Unit = {},
): ResolvedDocument {
    val meta = Laminate(descriptor.documentMeta, page.pageMeta)
    val documentBuilder = PageBasedDocumentBuilder(page, dataName, meta).apply {
        descriptor.fragments.forEach {
            fragment(it)
        }
        documentBlock()
    }

    val templates = FtlDocumentProcessor(page.context, documentBuilder, page = page, strict = options.strict, defaults = options.meta)
    val links = WebPageTextProcessor(page)

    // text is processed as a template; snark:// links in href and src attributes are resolved as well.
    // Fragments are rendered once; ${ref(...)} numbers are filled in afterwards, so they can point forward.
    val content = createHTML(prettyPrint = false).div {
        postprocess(templates, TextProcessor { text -> links.process(templates.process(text)) }) {
            documentBuilder.fragments.forEach { (name, fragment) ->
                templates.currentFragment = name.toString()
                // the output of a data fragment is marked, so that its rendered HTML can be found (FRAGMENT_MARKER)
                if (!name.isEmpty()) consumer.onTagComment(FRAGMENT_MARKER + name)
                fragment(fragment)
                if (!name.isEmpty()) consumer.onTagComment(FRAGMENT_END_MARKER + name)
            }
        }
    }.removePrefix("<div>").removeSuffix("</div>")

    val assets = buildMap {
        page.data.branch(dataName)?.filterByType<Binary>()?.forEach { if (!it.name.isHidden()) put(it.name.toWebPath(), it) }
    }.toSortedMap()

    val rendered = ResolvedDocument(
        descriptor = descriptor,
        meta = Laminate(meta, options.meta),
        bodyHtml = templates.resolveReferences(content),
        labels = LabelIndex(templates.labels.toMap()),
        references = templates.references.toList(),
        assets = assets,
        diagnostics = templates.diagnostics,
    )

    // context passes are taken in the order of their names, so that passes of equal order are applied predictably
    val contextPasses = page.context.gather<DocumentPass>(DocumentPass.DF_TYPE, inherit = true)
        .entries.sortedBy { it.key.toString() }.map { it.value }
    return (contextPasses + options.passes).sortedBy { it.order }.fold(rendered) { document, pass ->
        pass.apply(document)
    }
}
