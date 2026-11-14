package space.kscience.snark.html.document

import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.html.HtmlSite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.parseDirectory
import space.kscience.snark.html.static.staticSite
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains

class DocumentBuilderTest {

    @Test
    fun markupFragmentIsRendered(@TempDir directory: Path) {
        val dataDirectory = directory.resolve("data")
        dataDirectory.resolve("doc").createDirectories().resolve("document.yaml").writeText(
            """
            title: Markup
            fragments:
              - type: markup
                text: "**bold**"
              - type: markup
                text: "<em>raw</em> **html**"
                meta:
                  contentType: html
            """.trimIndent()
        )
        val output = directory.resolve("site")

        val snark = Context { plugin(SnarkHtml) }.request(SnarkHtml)
        snark.staticSite(snark.parseDirectory(dataDirectory), output, content = HtmlSite { allDocuments() })

        val html = output.resolve("doc.html").readText()
        // Markdown is the default content type
        assertContains(html, "<strong>bold</strong>")
        // the content type from the fragment meta selects the reader
        assertContains(html, "<em>raw</em> **html**")
    }
}
