package space.kscience.snark.html

import kotlinx.html.FlowContent
import kotlinx.html.div
import kotlinx.html.stream.createHTML
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.names.Name
import space.kscience.snark.html.static.StaticSiteContext
import java.nio.file.Path

/**
 * Render [block] in a page of a static site with host `http://test` and return the HTML without the wrapping `div`.
 * Nothing is written to disk.
 */
internal fun renderInPage(block: context(PageContextWithData) FlowContent.() -> Unit): String {
    val site = StaticSiteContext(
        context = Context { plugin(SnarkHtml) },
        siteMeta = Meta.EMPTY,
        baseUri = "http://test",
        path = emptyList(),
        siteRoute = Name.EMPTY,
        parent = null,
        outputPath = Path.of("unused")
    )
    val page = StaticSiteContext.StaticPageContext(site, "http://test", Name.EMPTY, Meta.EMPTY)
    return createHTML(prettyPrint = false).div {
        context(PageContextWithData(page, DataTree.EMPTY)) { block() }
    }.removePrefix("<div>").removeSuffix("</div>")
}
