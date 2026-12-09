package space.kscience.snark.html.static

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.buffered
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.meta
import space.kscience.dataforge.io.Binary
import space.kscience.dataforge.io.writeBinary
import space.kscience.dataforge.meta.*
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.isEmpty
import space.kscience.dataforge.names.plus
import space.kscience.dataforge.workspace.FileDataTree
import space.kscience.snark.html.*
import java.nio.file.Path
import kotlin.io.path.*
import kotlin.reflect.typeOf


/**
 * Page files of a static site, as paths relative to the site root (`blog/index.html`). The first pass of
 * [staticSite] fills it without writing anything, so a link can name a page that is rendered later.
 */
internal class StaticPageFiles(private val root: Path) {
    val files: MutableSet<String> = mutableSetOf()

    /** Set while the first pass only collects the page files. */
    var collecting: Boolean = false

    fun add(file: Path) {
        files += root.relativize(file).joinToString("/")
    }
}

/**
 * An implementation of [SiteContext] to render site as a static directory [outputPath]
 */
internal class StaticSiteContext(
    override val context: Context,
    override val siteMeta: Meta,
    private val baseUri: String,
    override val path: List<String>,
    override val siteRoute: Name,
    override val parent: SiteContext?,
    private val outputPath: Path,
    internal val pageFiles: StaticPageFiles = StaticPageFiles(outputPath),
) : SiteContext {

    @OptIn(ExperimentalPathApi::class)
    override fun static(route: Name, data: Data<Binary>) {
        if (pageFiles.collecting) return
        //if data is a file, copy it
        data.meta[FileDataTree.FILE_PATH_KEY]?.string?.let {
            val file = Path.of(it)
            val targetPath = outputPath.resolve(route.toWebPath())
            targetPath.parent.createDirectories()
            file.copyToRecursively(targetPath, followLinks = false, overwrite = true)
            //success, don't do anything else
            return
        }

        if (data.type != typeOf<Binary>()) error("Can't directly serve file of type ${data.type}")
        val targetPath = outputPath.resolve(route.toWebPath())
        targetPath.parent.createDirectories()
        runBlocking(Dispatchers.IO) {
            val binary = data.await()
            targetPath.outputStream().asSink().buffered().use {
                it.writeBinary(binary)
            }
        }
    }

    class StaticPageContext(
        override val site: StaticSiteContext,
        override val hostUri: String,
        override val pageRoute: Name,
        override val pageMeta: Meta,
    ) : PageContext {

        /**
         * A page `n` is the file `n.html`; if there is no such page but there is `n/index.html` (the index page of a
         * `route {}` block or a sub-site `n`), the link leads to that file.
         */
        override fun resolvePageRef(pageName: Name, targetSite: SiteContext): String {
            if (pageName.isEmpty()) return resolveRef("index.html", targetSite)
            val page = pageName.toWebPath()
            val prefix = targetSite.path.joinToString("") { "$it/" }
            val files = site.pageFiles.files
            val file = if ("$prefix$page.html" !in files && "$prefix$page/index.html" in files) {
                "$page/index.html"
            } else "$page.html"
            return resolveRef(file, targetSite)
        }
    }

    override fun page(route: Name, data: DataTree<*>?, pageMeta: Meta, content: HtmlPage) {
        val newPath = if (route.isEmpty()) {
            outputPath.resolve("index.html")
        } else {
            outputPath.resolve(route.toWebPath() + ".html")
        }
        if (pageFiles.collecting) {
            pageFiles.add(newPath)
            return
        }

        val modifiedPageMeta = pageMeta.toMutableMeta().apply {
            "name" put route.toString()
        }

        newPath.parent.createDirectories()

        val pageContext = StaticPageContext(this, baseUri, siteRoute + route, Laminate(modifiedPageMeta, siteMeta))
        newPath.writeText(HtmlPage.createHtmlString(pageContext, data, content))
    }

    override fun route(route: Name, data: DataTree<*>?, siteMeta: Meta, content: HtmlSite) {
        val siteContextWithData = SiteContextWithData(
            StaticSiteContext(
                context = context,
                siteMeta = Laminate(siteMeta, this@StaticSiteContext.siteMeta),
                baseUri = baseUri,
                // a route block keeps the path of its site, as in Ktor
                path = path,
                siteRoute = route,
                parent = parent,
                outputPath = outputPath.resolve(route.toWebPath()),
                pageFiles = pageFiles,
            ),
            data ?: DataTree.EMPTY
        )
        with(content) {
            with(siteContextWithData) {
                renderSite()
            }
        }
    }

    override fun site(route: Name, data: DataTree<*>?, siteMeta: Meta, content: HtmlSite) {
        val siteContextWithData = SiteContextWithData(
            StaticSiteContext(
                context = context,
                siteMeta = Laminate(siteMeta, this@StaticSiteContext.siteMeta),
                baseUri = baseUri,
                // a sub-site path continues the path of its parent, as in Ktor
                path = path + route.tokens.map { it.toStringUnescaped() },
                // the path of a sub-site already holds its route, as in Ktor
                siteRoute = Name.EMPTY,
                parent = this,
                outputPath = outputPath.resolve(route.toWebPath()),
                pageFiles = pageFiles,
            ),
            data ?: DataTree.EMPTY
        )
        with(content) {
            with(siteContextWithData) {
                renderSite()
            }
        }
    }

}

/**
 * Create a static site using given [content] in provided [outputPath].
 * Use [siteUri] as a base for all resolved URLs. By default, use [outputPath] absolute path as a base.
 *
 * The site is traversed twice: the first pass only collects the files of all pages, so a link to the index page of
 * a `route {}` block or a sub-site (`blog`) leads to the file the page is written to (`blog/index.html`). The code
 * of [content] outside page bodies runs in both passes.
 */
public fun SnarkHtml.staticSite(
    data: DataTree<*>?,
    outputPath: Path,
    siteUri: String = outputPath.absolute().toUri().toString().removeSuffix("/"),
    siteMeta: Meta = data?.meta ?: Meta.EMPTY,
    content: HtmlSite,
) {
    val pageFiles = StaticPageFiles(outputPath)
    val siteContextWithData = SiteContextWithData(
        StaticSiteContext(context, siteMeta, siteUri, emptyList(), Name.EMPTY, null, outputPath, pageFiles),
        data ?: DataTree.EMPTY
    )
    listOf(true, false).forEach { collecting ->
        pageFiles.collecting = collecting
        with(content) {
            with(siteContextWithData) {
                renderSite()
            }
        }
    }
}