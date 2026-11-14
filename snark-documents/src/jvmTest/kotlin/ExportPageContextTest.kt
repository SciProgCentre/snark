package space.kscience.snark.html.document

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.dataforge.names.asName
import space.kscience.dataforge.names.parseAsName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.parseDirectory
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

class ExportPageContextTest {

    private val context = Context { plugin(SnarkHtml) }

    @Test
    fun linksAreRelativeToTheDocumentFile() {
        val export = ExportPageContext(context, "doc".asName())
        // files of the document directory and the document itself
        assertEquals("figures/a.png", export.resolveRef("doc/figures/a.png"))
        assertEquals("doc.html", export.resolvePageRef("doc".asName()))
        assertEquals(emptyList(), export.diagnostics)

        // the rest of the site is not exported: without a site address a link is reported once
        assertEquals("#", export.resolvePageRef("other.page".parseAsName()))
        assertEquals("#", export.resolvePageRef("other.page".parseAsName()))
        assertEquals("#", export.resolveRef("css/site.css"))
        assertEquals(
            listOf(ExportPageContext.PAGE_CODE, ExportPageContext.FILE_CODE),
            export.diagnostics.map { it.code }
        )

        val published = ExportPageContext(
            context, "doc".asName(), Meta { ExportPageContext.BASE_URL_KEY put "https://example.org/" }
        )
        assertEquals("https://example.org/other/page", published.resolvePageRef("other.page".parseAsName()))
        assertEquals("https://example.org/css/site.css", published.resolveRef("css/site.css"))
        assertEquals(emptyList(), published.diagnostics)
    }

    @Test
    fun documentIsRenderedForExport(@TempDir directory: Path) {
        val documentDirectory = directory.resolve("doc").createDirectories()
        documentDirectory.resolve("document.yaml").writeText(
            """
            fragments:
              - type: image
                ref: figures/a.png
              - type: data
                name: body
            """.trimIndent()
        )
        documentDirectory.resolve("body.md").writeText(
            "<div><img src=\"\${documentRef(\"figures/a.png\")}\" alt=\"plot\"></div>\n\n" +
                    "[another page](\${resolvePageRef(\"other\")})"
        )
        documentDirectory.resolve("figures").createDirectories().resolve("a.png").writeBytes(byteArrayOf(1, 2, 3))

        val data = context.request(SnarkHtml).parseDirectory(directory)
        val descriptor = DocumentDescriptor.read(runBlocking { data["doc.document"]!!.await() } as Meta)
        val resolved = runBlocking {
            ExportPageContext(context, "doc".asName()).renderDocument(data, "doc".asName(), descriptor)
        }

        assertContains(resolved.bodyHtml, """<img class="snark-image" src="figures/a.png"""")
        assertContains(resolved.bodyHtml, """<img src="figures/a.png" alt="plot">""")
        assertContains(resolved.bodyHtml, """<a href="#">another page</a>""")
        // the unresolved page link is the only problem: the site root is not asked for unless it is used
        assertEquals(listOf(ExportPageContext.PAGE_CODE), resolved.diagnostics.map { it.code })
    }
}
