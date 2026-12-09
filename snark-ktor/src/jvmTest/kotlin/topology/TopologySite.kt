// LLM generated code: the test site of R1-11 T1 and a site context that records the pages of a site.
package space.kscience.snark.ktor.topology

import kotlinx.html.*
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.meta.*
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.parseAsName
import space.kscience.snark.html.*

/** A page of a site: its name relative to the site root (`sub/blog/first`) and whether it is an index page. */
internal data class PageRecord(val name: String, val index: Boolean)

/** The meta key with the name of a page, as the test site intends it. */
internal const val PAGE_NAME_KEY = "test.page"

/**
 * A site context that records every page with the name the site intends for it, computed from the nesting of
 * `site {}` and `route {}` blocks independently of the topology, and passes the name to the page in [PAGE_NAME_KEY].
 */
internal class RecordingSiteContext(
    private val origin: SiteContext,
    private val prefix: List<String>,
    private val pages: MutableList<PageRecord>,
) : SiteContext by origin {

    private fun Name.webTokens() = tokens.map { it.toStringUnescaped() }

    override fun page(route: Name, data: DataTree<*>?, pageMeta: Meta, content: HtmlPage) {
        val name = (prefix + route.webTokens()).joinToString("/")
        pages += PageRecord(name, route.tokens.isEmpty())
        origin.page(route, data, pageMeta.copy { PAGE_NAME_KEY put name }, content)
    }

    override fun route(route: Name, data: DataTree<*>?, siteMeta: Meta, content: HtmlSite) =
        origin.route(route, data, siteMeta, recorded(content, prefix + route.webTokens(), pages))

    override fun site(route: Name, data: DataTree<*>?, siteMeta: Meta, content: HtmlSite) =
        origin.site(route, data, siteMeta, recorded(content, prefix + route.webTokens(), pages))
}

/** Render [content] with a [RecordingSiteContext] that adds the pages to [pages]. */
internal fun recorded(content: HtmlSite, prefix: List<String>, pages: MutableList<PageRecord>): HtmlSite = HtmlSite {
    val inner = siteContextWithData
    context(SiteContextWithData(RecordingSiteContext(inner.site, prefix, pages), inner.siteData)) {
        with(content) { renderSite() }
    }
}

/** A page with the intended page name in `head` and a postprocessed body. */
context(_: SiteContextWithData)
private fun testPage(route: String, block: context(PageContextWithData) FlowContent.() -> Unit) = page(route) {
    val pageContext = contextOf<PageContextWithData>()
    head {
        meta(name = "test:page", content = pageContext.pageMeta[PAGE_NAME_KEY].string ?: "")
        title(route)
    }
    body {
        postprocess {
            context(pageContext) { block() }
        }
    }
}

/** A link with the name of the page (and file) it must lead to in `data-target`. */
private fun FlowContent.targetLink(href: String, target: String, text: String) =
    a(href = href) { attributes["data-target"] = target; +text }

/**
 * The test site of R1-11: pages at the root, a `route {}` block, a sub-site with a `route {}` block inside and a
 * sub-site of the second level; locators in every kind of position; a fragment that prints page metadata.
 * Data comes from `resources/topology-site`.
 */
internal val topologySite = HtmlSite {
    static("files")

    testPage("") {
        val page = contextOf<PageContextWithData>()
        listOf("article", "assets", "meta", "blog", "blog/second", "sub", "sub/blog/first", "sub/inner").forEach {
            p { targetLink(page.resolvePageRef(it.replace('/', '.').parseAsName()), it, it) }
        }
    }

    testPage("article") {
        fragment(resolvePageFragment("article")!!)
        p {
            targetLink(resolveSmartRef("#fig-1"), "article", "Figure 1")
            +" in "
            targetLink(resolveSmartRef("#sec-intro"), "article", "the introduction")
        }
    }

    // locators in positions other than `a@href` and `img@src`, as links and as templates
    testPage("assets") {
        link(rel = "stylesheet", href = "snark://ref/files/style.css") { attributes["data-target"] = "files/style.css" }
        script(src = "snark://ref/files/app.js") { attributes["data-target"] = "files/app.js" }
        script(src = "\${resolveRef(\"files/app.js\")}") { attributes["data-target"] = "files/app.js" }
        picture {
            source { attributes["srcset"] = "snark://ref/files/pic.svg"; attributes["data-target"] = "files/pic.svg" }
            // attributes of a tag with a `snark:` link can't be changed in its block: the postprocessor replaces the tag
            IMG(attributesMapOf("src", "snark://ref/files/pic.svg", "alt", "picture", "data-target", "files/pic.svg"), consumer)
                .visit {}
        }
        video { poster = "snark://ref/files/pic.svg"; attributes["data-target"] = "files/pic.svg" }
    }

    testPage("meta") {
        fragment(resolvePageFragment("meta")!!)
    }

    route("blog") {
        testPage("") {
            val page = contextOf<PageContextWithData>()
            h1 { id = "top"; +"Blog" }
            p { targetLink(page.resolveRelativePageRef("first".parseAsName()), "blog/first", "First post") }
            p { targetLink(resolveSmartRef("#top"), "blog", "Top") }
        }
        testPage("first") {
            val page = contextOf<PageContextWithData>()
            div { id = "post"; fragment(resolvePageFragment("blog.first")!!) }
            p { targetLink(resolveSmartRef("#post"), "blog/first", "This post") }
            p { targetLink(page.resolvePageRef("blog.second".parseAsName()), "blog/second", "Next post") }
        }
        testPage("second") {
            val page = contextOf<PageContextWithData>()
            p { id = "post"; targetLink(page.resolvePageRef("blog.first".parseAsName()) + "#post", "blog/first", "Previous post") }
        }
    }

    site("sub") {
        testPage("") {
            val page = contextOf<PageContextWithData>()
            h1 { id = "top"; +"Sub-site" }
            p { targetLink(page.homeRef, "sub", "Home of the sub-site") }
            p { targetLink(page.resolvePageRef("blog.first".parseAsName()), "sub/blog/first", "Blog of the sub-site") }
        }
        route("blog") {
            testPage("first") {
                val page = contextOf<PageContextWithData>()
                p { id = "post"; targetLink(resolveSmartRef("#post"), "sub/blog/first", "This post") }
                p { targetLink(page.homeRef, "sub", "Home of the sub-site") }
            }
        }
        site("inner") {
            testPage("") {
                val page = contextOf<PageContextWithData>()
                h1 { id = "top"; +"Inner sub-site" }
                p { targetLink(page.homeRef, "sub/inner", "Home of the inner sub-site") }
                p { targetLink(resolveSmartRef("#top"), "sub/inner", "Top") }
            }
        }
    }
}
