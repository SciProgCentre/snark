package space.kscience.snark.html.document

import kotlinx.html.div
import kotlinx.html.stream.createHTML
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.branch
import space.kscience.dataforge.data.forEach
import space.kscience.dataforge.io.Binary
import space.kscience.dataforge.meta.Laminate
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.names.Name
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
 * A rendered document: the single source for the site page and other output formats.
 *
 * @param meta effective document metadata
 * @param bodyHtml HTML of the document body with numbers and references filled in; no `<html>`, `<head>` or title
 * @param references every `${ref()}` of the document, in document order
 * @param assets files of the document directory by relative path (`figures/plot.png`), sorted by path
 */
public class ResolvedDocument(
    public val descriptor: DocumentDescriptor,
    public val meta: Meta,
    public val bodyHtml: String,
    public val labels: LabelIndex,
    public val references: List<ReferenceUse>,
    public val assets: Map<String, Data<Binary>>,
    public val diagnostics: List<Diagnostic>,
)

/**
 * Renders a document once. Does not register pages or static files.
 *
 * Links are resolved by the page in the context, so the same document can be rendered for different site topologies.
 *
 * @param dataName name of the document directory in the page data
 * @param documentBlock adds fragments after the fragments of the [descriptor]
 */
context(page: PageContextWithData)
public suspend fun renderDocument(
    dataName: Name,
    descriptor: DocumentDescriptor,
    documentBlock: DocumentBuilder.() -> Unit = {},
): ResolvedDocument {
    val meta = Laminate(descriptor.documentMeta, page.pageMeta)
    val documentBuilder = PageBasedDocumentBuilder(page, dataName, meta).apply {
        descriptor.fragments.forEach {
            fragment(it)
        }
        documentBlock()
    }

    val templates = FtlDocumentProcessor(page.context, documentBuilder, page = page)
    val links = WebPageTextProcessor(page)

    // text is processed as a template; snark:// links in href and src attributes are resolved as well.
    // Fragments are rendered once; ${ref(...)} numbers are filled in afterwards, so they can point forward.
    val content = createHTML(prettyPrint = false).div {
        postprocess(templates, TextProcessor { text -> links.process(templates.process(text)) }) {
            documentBuilder.fragments.forEach { (name, fragment) ->
                templates.currentFragment = name.toString()
                fragment(fragment)
            }
        }
    }.removePrefix("<div>").removeSuffix("</div>")

    val assets = buildMap {
        page.data.branch(dataName)?.filterByType<Binary>()?.forEach { put(it.name.toWebPath(), it) }
    }.toSortedMap()

    return ResolvedDocument(
        descriptor = descriptor,
        meta = meta,
        bodyHtml = templates.resolveReferences(content),
        labels = LabelIndex(templates.labels.toMap()),
        references = templates.references.toList(),
        assets = assets,
        diagnostics = templates.diagnostics,
    )
}
