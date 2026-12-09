package space.kscience.snark.html

import kotlinx.html.*
import kotlinx.html.stream.createHTML
import space.kscience.dataforge.data.DataSink
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.data.writeValue
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.Name
import space.kscience.snark.SnarkBuilder

@SnarkBuilder
public fun interface HtmlPage {

    context(page: PageContextWithData)
    public fun HTML.renderPage()

    public companion object {

        private const val HTML_HEADER = "<!DOCTYPE html>\n"

        /** The `name` of the `meta` element whose `content` is the full name of the page ([SiteContext.PAGE_NAME_KEY]). */
        public const val PAGE_META_NAME: String = "snark:page"

        /**
         * Render [page]. The `head` of the page gets `<meta name="snark:page" content="<page name>">`, so a reader of
         * the page knows its name without knowing the topology; a page without `head` gets one.
         */
        public fun createHtmlString(
            pageContext: PageContext,
            dataSet: DataTree<*>?,
            page: HtmlPage,
        ): String {
            val pageName = pageContext.pageMeta[SiteContext.PAGE_NAME_KEY].string ?: pageContext.pageRoute.toString()
            return HTML_HEADER + PageNameConsumer(createHTML(true), pageName).html {
                context(PageContextWithData(pageContext, dataSet ?: DataTree.EMPTY)) {
                    with(page) {
                        renderPage()
                    }
                }
            }
        }
    }
}

/** Adds the `snark:page` meta element at the end of `head`, or a `head` with it before `body`. */
private class PageNameConsumer<R>(private val downstream: TagConsumer<R>, private val pageName: String) :
    TagConsumer<R> by downstream {

    private var written = false

    private fun meta() {
        written = true
        META(attributesMapOf("name", HtmlPage.PAGE_META_NAME, "content", pageName), this).visit {}
    }

    override fun onTagStart(tag: Tag) {
        if (tag.tagName == "body" && !written) HEAD(emptyMap(), this).visit { meta() }
        downstream.onTagStart(tag)
    }

    override fun onTagEnd(tag: Tag) {
        if (tag.tagName == "head" && !written) meta()
        downstream.onTagEnd(tag)
    }
}


// data builders

public suspend fun DataSink<Any>.page(
    name: Name,
    pageMeta: Meta = Meta.EMPTY,
    block: context(PageContextWithData) HTML.() -> Unit,
) {
    val page = HtmlPage(block)
    writeValue<HtmlPage>(name, page, pageMeta)
}