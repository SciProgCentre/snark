package space.kscience.snark.html.document

import space.kscience.dataforge.context.Context
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.io.Binary
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.isEmpty
import space.kscience.dataforge.names.lastOrNull
import space.kscience.snark.html.HtmlPage
import space.kscience.snark.html.HtmlSite
import space.kscience.snark.html.PageContext
import space.kscience.snark.html.PageContextWithData
import space.kscience.snark.html.SiteContext
import space.kscience.snark.html.toWebPath

/** A site that only carries the context and metadata of an export: it has no pages or files of its own. */
private class ExportSiteContext(override val context: Context, override val siteMeta: Meta) : SiteContext {
    override val parent: SiteContext? get() = null
    override val path: List<String> get() = emptyList()
    override val siteRoute: Name get() = Name.EMPTY

    private fun unsupported(): Nothing = error("An export context does not register pages or files")

    override fun static(route: Name, data: Data<Binary>): Unit = unsupported()
    override fun page(route: Name, data: DataTree<*>?, pageMeta: Meta, content: HtmlPage): Unit = unsupported()
    override fun route(route: Name, data: DataTree<*>?, siteMeta: Meta, content: HtmlSite): Unit = unsupported()
    override fun site(route: Name, data: DataTree<*>?, siteMeta: Meta, content: HtmlSite): Unit = unsupported()
}

/**
 * The third topology next to a static site and a server: one document exported to a single directory.
 *
 * The document file and the files of the document directory lie side by side (`article.html`, `figures/a.png`),
 * so links to them are relative to the document file. Other pages and files of the site are not exported: links to
 * them are absolute if the metadata has `site.baseUrl`; otherwise the link is `#` and a diagnostic is added to
 * [diagnostics].
 *
 * @param pageRoute route of the document in the site, the same as for [document]
 * @param pageMeta page metadata; `site.baseUrl` is the address of the published site, without a trailing `/`
 * @param fileName name of the exported document file
 */
public class ExportPageContext(
    context: Context,
    override val pageRoute: Name,
    override val pageMeta: Meta = Meta.EMPTY,
    public val fileName: String = (pageRoute.lastOrNull()?.body ?: "index") + ".html",
) : PageContext {

    override val site: SiteContext = ExportSiteContext(context, pageMeta)

    override val hostUri: String get() = ""

    private val baseUrl: String? get() = pageMeta[BASE_URL_KEY].string?.removeSuffix("/")

    private val collectedDiagnostics = linkedSetOf<Diagnostic>()

    /** Links that could not be resolved in the export, each reported once. */
    public val diagnostics: List<Diagnostic> get() = collectedDiagnostics.toList()

    private fun external(path: String, code: String, what: String): String = baseUrl?.let { base ->
        if (path.isEmpty()) base else "$base/$path"
    } ?: run {
        collectedDiagnostics += Diagnostic(
            code = code,
            severity = Severity.WARNING,
            message = "A link to the $what '$path' can't be resolved in an export without a site address.",
            location = null,
            hint = "Set `site.baseUrl` in the metadata or remove the link.",
        )
        "#"
    }

    /**
     * A file of the document directory (`<document route>/figures/a.png`) is resolved to a path relative to the
     * document file (`figures/a.png`); any other file is a file of the site.
     */
    override fun resolveRef(ref: String, targetSite: SiteContext): String {
        val documentPrefix = pageRoute.toWebPath() + "/"
        return when {
            pageRoute.isEmpty() -> ref.removePrefix("/")
            ref.startsWith(documentPrefix) -> ref.removePrefix(documentPrefix)
            else -> external(ref.removePrefix("/"), FILE_CODE, "site file")
        }
    }

    override fun resolvePageRef(pageName: Name, targetSite: SiteContext): String =
        if (pageName == pageRoute) fileName else external(pageName.toWebPath(), PAGE_CODE, "site page")

    public companion object {
        public const val BASE_URL_KEY: String = "site.baseUrl"
        public const val PAGE_CODE: String = "link.external.page"
        public const val FILE_CODE: String = "link.external.file"
    }
}

/**
 * Renders a document of [data] for export, see [renderDocument]. Link diagnostics of this context are added to the
 * diagnostics of the result.
 *
 * @param dataName name of the document directory in [data]
 */
public suspend fun ExportPageContext.renderDocument(
    data: DataTree<*>,
    dataName: Name,
    descriptor: DocumentDescriptor,
    options: RenderOptions = RenderOptions(),
): ResolvedDocument {
    val resolved = context(PageContextWithData(this, data)) {
        renderDocument(dataName, descriptor, options)
    }
    return resolved.copy(diagnostics = resolved.diagnostics + diagnostics)
}
