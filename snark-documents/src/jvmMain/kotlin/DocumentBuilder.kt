package space.kscience.snark.html.document

import kotlinx.coroutines.runBlocking
import kotlinx.html.*
import org.jsoup.Jsoup
import space.kscience.dataforge.context.error
import space.kscience.dataforge.context.info
import space.kscience.dataforge.context.warn
import space.kscience.dataforge.context.logger
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.*
import space.kscience.dataforge.io.Binary
import space.kscience.dataforge.meta.Laminate
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.put
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.*
import space.kscience.dataforge.workspace.filterByType
import space.kscience.snark.SnarkContext
import space.kscience.snark.html.*
import kotlin.reflect.typeOf

/**
 *  A context for building a single document
 */
public interface DocumentBuilder : SnarkContext {

    public val route: Name

    public val documentMeta: Meta

    public val data: DataTree<*>

    public suspend fun fragment(fragment: Data<*>, overrideMeta: Meta? = null)

    public suspend fun fragment(fragment: DocumentFragment, overrideMeta: Meta? = null)
}

context(site: SiteContextWithData)
public suspend fun DocumentBuilder.fragment(fragmentName: Name) {
    this.fragment(site.siteData[fragmentName] ?: error("Can't find data fragment for $fragmentName in site data."))
}

context(site: SiteContextWithData)
public suspend fun DocumentBuilder.fragment(fragmentName: String) {
    this.fragment(site.siteData[fragmentName] ?: error("Can't find data fragment for $fragmentName in site data."))
}

internal class PageBasedDocumentBuilder(
    val page: PageContextWithData,
    private val dataRootName: Name,
    override val documentMeta: Meta,
) : DocumentBuilder {
    override val route: Name get() = page.pageRoute
    override val data: DataTree<*> = page.data.branch(dataRootName) ?: DataTree.EMPTY

    // fragments with the name of the data they come from
    val fragments = mutableListOf<Pair<Name, PageFragment>>()

    // fragments written in the descriptor itself are attributed to the descriptor
    private var fragmentName: Name = dataRootName + "document"

    fun fragment(pageFragment: PageFragment) {
        fragments.add(fragmentName to pageFragment)
    }

    override suspend fun fragment(fragment: DocumentFragment, overrideMeta: Meta?) {
        when (fragment) {
            is ImageDocumentFragment -> fragment {
                val page =
                figure("snark-figure") {
                    img(classes = "snark-image") {
                        src = page.resolveRef(this@PageBasedDocumentBuilder.route.toWebPath() + "/" + fragment.ref)
                        alt = fragment.meta["alt"].string ?: ""
                    }
                    fragment.meta["caption"].string?.let { caption ->
                        figcaption("snark-figure-caption") { +caption }
                    }
                }
            }

            is MarkupDocumentFragment -> {
                val snarkHtml = page.context.request(SnarkHtml)
                // the content type is taken from the fragment meta, Markdown by default
                val meta = Laminate(fragment.meta, Meta { SnarkHtml.CONTENT_TYPE_KEY put "text/markdown" })
                fragment(snarkHtml.parseMarkup(Name.EMPTY, fragment.text, meta))
            }

            is DataDocumentFragment -> {
                val data = data[fragment.name]
                    ?: error("Can't find data with name ${fragment.name} for $fragment")
                val outerName = fragmentName
                fragmentName = dataRootName + fragment.name
                try {
                    fragment(data)
                } finally {
                    fragmentName = outerName
                }
            }

            is ListDocumentFragment -> {
                val meta = Laminate(overrideMeta, fragment.meta)
                fragment.fragments.forEach { fragment(it, meta) }
            }

            is LayoutDocumentFragment -> TODO("Layouts are not implemented")
        }
    }

    override suspend fun fragment(fragment: Data<*>, overrideMeta: Meta?) {
        when (fragment.type) {
            typeOf<PageFragment>() -> fragment(fragment.await() as PageFragment)
            typeOf<DocumentFragment>() -> fragment(
                fragment.await() as DocumentFragment,
                Laminate(overrideMeta, data.meta)
            )

            typeOf<String>() -> fragment(
                MarkupDocumentFragment(fragment.await() as String, fragment.meta),
                overrideMeta
            )

            else -> error("Unsupported data type: ${fragment.type}")
        }
    }
}

context(site: SiteContextWithData)
public fun document(
    dataName: Name,
    descriptor: DocumentDescriptor = DocumentDescriptor.empty(),
    route: Name = dataName,
    headers: MetaDataContent.() -> Unit = {},
    options: RenderOptions = RenderOptions(),
    documentBlock: DocumentBuilder.() -> Unit = {},
): Unit {
    // files keep their path inside the document directory: figures/plot.png is served at <route>/figures/plot.png
    siteData.branch(dataName)?.filterByType<Binary>()?.forEach {
        if (!it.name.isHidden()) site.static(route + it.name, it)
    }
    page(route, descriptor.documentMeta ?: Meta.EMPTY) {
        val pageContext = contextOf<PageContextWithData>()
        val documentPath = route.toWebPath()
        //TODO think about avoiding blocking
        val resolved = runBlocking { renderDocument(dataName, descriptor, options, documentBlock) }

        head {
            title(descriptor.title ?: "Snark document")
            headers()
            descriptor.stylesheets?.forEach {
                link(rel = "stylesheet", href = pageContext.resolveRef("$documentPath/$it"))
            }
            descriptor.scripts?.forEach {
                script(src = pageContext.resolveRef("$documentPath/$it")) { defer = true }
            }
        }
        body {
            h1("title") { +(descriptor.title ?: dataName.toString()) }
            descriptor.authors.forEach {
                div("author") {
                    div("author-name") { +it.name }
                    it.affiliation?.let { affiliation -> div("author-affiliation") { +affiliation } }
                }
            }

            unsafe { +resolved.bodyHtml.withResolvedFileLinks(resolved.assets.keys) { pageContext.resolveRef("$documentPath/$it") } }
            resolved.diagnostics.forEach { diagnostic ->
                val text = "Document $route, fragment ${diagnostic.location?.fragment}: ${diagnostic.message}"
                if (diagnostic.severity == Severity.ERROR) {
                    site.context.logger.error { text }
                } else {
                    site.context.logger.warn { text }
                }
            }
        }
    }
}

/**
 * Document directories of the site data with their manifests (the metadata item named `document`), sorted by the
 * directory name.
 */
context(site: SiteContextWithData)
public fun documentManifests(): List<Pair<Name, Meta>> {
    val documentData = buildList {
        siteData.forEach {
            if (it.type == typeOf<Meta>() && it.name.endsWith("document")) add(it)
        }
    }.sortedBy { it.name.toString() }

    return runBlocking {
        documentData.map { it.name.cutLast() to it.await() as Meta }
    }
}

context(site: SiteContextWithData)
public fun allDocuments(
    headers: MetaDataContent.() -> Unit = {},
) {
    val descriptors = documentManifests().map { (directory, manifest) -> directory to DocumentDescriptor.read(manifest) }

    // Documents are registered one by one in the calling thread, ordered by data name:
    // route registration of a site (Ktor in particular) is not thread-safe.
    descriptors.forEach { (directory, descriptor) ->
        val route = descriptor.route?.parseAsName(false) ?: directory
        site.context.logger.info { "Loading document $route" }
        document(
            dataName = directory,
            descriptor = descriptor,
            route = route,
            headers = headers
        )
    }
}

/**
 * Passes write links to files of the document relative to the document directory (`figures/generated/a.svg`). A
 * page shows the body at its own route, so the `src` of an element that names one of the [files] is resolved by
 * [resolve]; other links are kept.
 */
internal fun String.withResolvedFileLinks(files: Set<String>, resolve: (String) -> String): String {
    if (files.none { contains("src=\"$it\"") }) return this
    val body = Jsoup.parseBodyFragment(this)
    body.outputSettings().prettyPrint(false)
    body.select("[src]").forEach { element ->
        val src = element.attr("src")
        if (src in files) element.attr("src", resolve(src))
    }
    return body.body().html()
}

/**
 * A file in a hidden directory or a hidden file, such as the caches in `.snark/`: not a file of the document, not
 * served by a site.
 */
internal fun Name.isHidden(): Boolean = tokens.any { it.body.startsWith(".") }
