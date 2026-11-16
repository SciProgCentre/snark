package space.kscience.snark.pdf

import org.jsoup.Jsoup
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.io.Binary
import space.kscience.dataforge.io.asBinary
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.LabelIndex
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: test of the print HTML (R0-08 T2)
class PrintHtmlTest {

    private val manifest = """
        id: print-2026
        language: ru
        license: CC-BY-4.0
        date: "2026-11-17"
        title: { ru: "Ленивые деревья", en: "Lazy trees" }
        abstract: { ru: "Краткая аннотация.", en: "A short abstract." }
        keywords: { ru: [деревья, метаданные], en: [trees, metadata] }
        contributors:
          - name: Ivanov I. I.
            affiliations: [{ name: SPC }]
          - name: Petrov P. P.
            affiliations: [{ name: SPC }, { name: MIPT }]
        fragments:
          - { type: data, name: body }
    """.trimIndent()

    private val profile = """
        id: print-journal
        version: 1
        journal: { title: { ru: "Журнал", en: "Journal" } }
        theme:
          stylesheets: [theme/article.css]
          print: theme/print.css
    """.trimIndent()

    private val body = """
        <p>Text <img src="figures/plot.png" alt="Plot"> and <img src="https://example.org/remote.png" alt="Remote">.</p>
        <script>alert("x")</script><iframe src="https://example.org/frame"></iframe>
    """.trimIndent()

    @Test
    fun thePrintHtmlIsSelfContainedWithATitleBlock(@TempDir root: Path) {
        val packageRoot = root.resolve("package").createDirectories()
        packageRoot.resolve("document.yaml").writeText(manifest)
        packageRoot.resolve("body.md").writeText("Text.\n")
        val profileRoot = root.resolve("profile")
        profileRoot.resolve("theme/fonts").createDirectories()
        profileRoot.resolve("profile.yaml").writeText(profile)
        profileRoot.resolve("theme/fonts/serif.woff2").writeBytes(byteArrayOf(1, 2, 3))
        profileRoot.resolve("theme/article.css").writeText(
            """
            @import url("https://fonts.googleapis.com/css2?family=Onest");
            @import "base.css";
            @font-face { font-family: Serif; src: url("fonts/serif.woff2") format("woff2"), url(https://cdn.example/serif.woff2); }
            """.trimIndent()
        )
        profileRoot.resolve("theme/base.css").writeText("body { color: black; }")
        profileRoot.resolve("theme/print.css").writeText("@page { size: A4; }")

        val png = byteArrayOf(-119, 80, 78, 71)
        val document = ResolvedDocument(
            DocumentDescriptor.empty(), Meta.EMPTY, body, LabelIndex(emptyMap()), emptyList(),
            mapOf("figures/plot.png" to Data.wrapValue<Binary>(png.asBinary())), emptyList(),
        )
        val pkg = Context { plugin(SnarkHtml) }.request(SnarkHtml).readPackage(packageRoot)
        val request = PdfRequest(document, pkg, JournalProfile.read(profileRoot))
        val file = writePrintHtml(request, root.resolve("out"))
        val html = file.readText()
        val page = Jsoup.parse(html)

        // nothing runs or comes from the network
        assertTrue(page.select("script, iframe, link, object, embed").isEmpty(), html)
        assertEquals(listOf("figures/plot.png"), page.select("[src]").map { it.attr("src") })
        assertTrue("https://" !in page.select("style").html(), page.select("style").html())
        // the styles of the profile are inside: the local import, the font as data, then the print style
        val css = page.select("style").html()
        assertTrue("body { color: black; }" in css && "data:font/woff2;base64,AQID" in css && css.trimEnd().endsWith("@page { size: A4; }"), css)
        assertEquals("https://example.org/remote.png", page.selectFirst("a.snark-external-image")!!.attr("href"))
        assertContentEquals(png, root.resolve("out/figures/plot.png").readBytes())

        // the title block comes from the manifest and the profile, in the package language first
        val block = page.selectFirst("header.snark-title-block")!!
        assertEquals("ru", page.selectFirst("html")!!.attr("lang"))
        assertEquals("Журнал", block.selectFirst(".snark-journal")!!.text())
        assertEquals(listOf("Ленивые деревья", "Lazy trees"), block.select(".snark-title").map { it.text() })
        assertEquals("Ivanov I. I.1, Petrov P. P.1,2", block.selectFirst(".snark-authors")!!.text())
        assertEquals(listOf("SPC", "MIPT"), block.select(".snark-affiliations li").map { it.text() })
        assertEquals(listOf("Аннотация. Краткая аннотация.", "Abstract. A short abstract."), block.select(".snark-abstract").map { it.text() })
        assertEquals(listOf("Ключевые слова: деревья, метаданные", "Keywords: trees, metadata"), block.select(".snark-keywords").map { it.text() })
        assertEquals("Лицензия: CC-BY-4.0 · DOI будет присвоен при публикации · Дата: 2026-11-17", block.selectFirst(".snark-publication")!!.text())

        // the same request gives the same file
        assertEquals(html, writePrintHtml(request, root.resolve("again")).readText())
    }
}
