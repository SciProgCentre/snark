package center.sciprog.snark.documents

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.allPackageDocuments
import space.kscience.snark.html.parseDirectory
import space.kscience.snark.html.static.staticSite
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists
import kotlin.io.path.listDirectoryEntries
import java.nio.file.Files
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.coroutines.runBlocking
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.RenderOptions
import space.kscience.snark.html.document.ResolvedDocument
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.jsoup.Jsoup
import space.kscience.snark.pandoc.Pandoc
import space.kscience.snark.pkg.renderMeta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.html.document.renderDocument
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Fixes the rendered article of `data/article`. Run the tests with `-Dsnark.updateGolden=true` to rewrite the
 * golden file after an intended change of the output.
 */
class ArticleGoldenTest {

    private val golden = Path("src/jvmTest/resources/golden/article.html")

    private val labelRegex = Regex("""<a class="snark-label" id="([a-z]+)-[^"]*" href="#[^"]*"[^>]*>(\d+)</a>""")
    private val refRegex = Regex("""<a class="snark-ref" href="#([^"]*)"[^>]*>""")
    private val idRegex = Regex(""" id="([^"]*)"""")

    /** The page body with all whitespace runs collapsed. */
    private fun body(html: String): String =
        html.substringAfter("<body>").substringBeforeLast("</body>").replace(Regex("""\s+"""), " ").trim()

    /** Reference key to "its target exists on the page". */
    private fun references(body: String): Set<Pair<String, Boolean>> {
        val ids = idRegex.findAll(body).map { it.groupValues[1] }.toSet()
        return refRegex.findAll(body).map { it.groupValues[1] }.map { it to (it in ids) }.toSet()
    }

    private fun staticArticle(directory: Path): String {
        val snark = Context {
            plugin(SnarkHtml)
            examplePlugins(renderDiagrams = updateGolden)
        }.request(SnarkHtml)
        snark.staticSite(snark.parseDirectory(dataDirectory), directory, siteUri = "http://localhost") {
            allPackageDocuments(dataDirectory = dataDirectory) { id -> exampleProfile(id) }
        }
        return body(directory.resolve("article.html").readText())
    }

    /** The article rendered for an export directory: the third topology. */
    private fun exportedArticle(): ResolvedDocument {
        val context = Context {
            plugin(SnarkHtml)
            examplePlugins(renderDiagrams = false)
        }
        val data = context.request(SnarkHtml).parseDirectory(dataDirectory)
        val name = "article".asName()
        return runBlocking {
            val manifest = data["article.document"]!!.await() as Meta
            val options = RenderOptions(meta = exampleProfile(manifest["profile"].string).renderMeta(manifest, dataDirectory.resolve("article")))
            ExportPageContext(context, name).renderDocument(data, name, DocumentDescriptor.read(manifest), options)
        }
    }

    private val updateGolden = System.getProperty("snark.updateGolden") == "true"

    /** Formulas need Pandoc: on the `PATH` or installed by the tests of `snark-pandoc`. */
    @Test
    @Tag("external")
    fun articleMatchesGoldenInAllTopologies(@TempDir directory: Path) = testApplication {
        assumeTrue(Pandoc.isAvailable(Path("../../snark-pandoc/pandoc").toAbsolutePath().normalize()), "Pandoc is not installed")
        val static = staticArticle(directory)

        // one line per block keeps the golden file diffs readable; whitespace is collapsed again on comparison
        if (updateGolden) golden.writeText(static.replace("> <", ">\n<") + "\n")
        assertTrue(golden.exists(), "No golden file $golden, run with -Dsnark.updateGolden=true")
        assertEquals(body(golden.readText()), static, "Static article differs from $golden")

        application { renderAllDocuments() }
        val served = body(client.get("/article").bodyAsText())

        // the design comes from the journal profile: its stylesheet is linked and served next to the article files
        val stylesheet = Path("../profiles/snark-journal-se/theme/article.css").readText()
        assertTrue("/article/theme/article.css\"" in directory.resolve("article.html").readText())
        assertEquals(stylesheet, directory.resolve("article/theme/article.css").readText())
        assertEquals(stylesheet, client.get("/article/theme/article.css").bodyAsText())
        // diagrams are committed SVG files served next to the article; the formula cache in .snark/ is not served
        assertTrue(directory.resolve("article/figures/generated").listDirectoryEntries("*.svg").isNotEmpty())
        assertTrue(Files.walk(directory).use { files -> files.noneMatch { ".snark" in it.toString() } })

        // NF-02: the page reads without scripts and network: no external scripts or style sheets, every formula is
        // MathML (only Section 4 of the paper is included: 387 formulas) and every diagram is a file of the article
        val page = Jsoup.parse(directory.resolve("article.html").readText())
        val external = page.select("script[src], link[href]").map { it.attr("src").ifEmpty { it.attr("href") } }
            .filter { Regex("""^(https?:)?//""").containsMatchIn(it) && !it.startsWith("http://localhost/") }
        assertEquals(emptyList(), external, "External scripts and style sheets")
        assertEquals(387, page.select("math").size, "MathML formulas")
        assertEquals(0, page.select(".math-error").size, "Formulas that can't be rendered")
        assertEquals(2, page.select("figure.snark-diagram img[src$=.svg]").size, "Diagrams")

        // the same references in the static site, on the server and in the export; every target exists, except the
        // sections of the chapters that are not part of the example (only Section 4 of the paper is included)
        val references = references(static)
        assertEquals(references, references(served))
        val exported = exportedArticle()
        assertEquals(references, references(exported.bodyHtml))
        // in the export the files of the article are linked relative to the article file
        assertTrue("src=\"figures/content-tree.png\"" in exported.bodyHtml)
        // known problems: sections of chapters that are not included, and sources cited only in those chapters
        assertEquals(setOf("ref.unknown", "cite.unused"), exported.diagnostics.map { it.code }.toSet())
        assertEquals(12, exported.bibliography.size)
        assertEquals(
            setOf("sec-architecture", "sec-dataforge", "sec-failures", "sec-mapping", "sec-topologies"),
            references.filterNot { it.second }.map { it.first }.toSet(),
            "References without targets"
        )
        assertTrue(references.any { it.second })

        // generated numbers by the key prefix of the label
        val numbers = labelRegex.findAll(static).groupBy({ it.groupValues[1] }, { it.groupValues[2].toInt() })
        assertEquals((1..13).toList(), numbers["def"], "Definitions")
        assertEquals((1..5).toList(), numbers["prop"], "Propositions")
        assertEquals((1..3).toList(), numbers["fig"], "Figures")
        // the reference list has the sources cited in the included chapter, numbered by the first mention
        val entries = Regex("""<li id="ref-[a-z0-9]+" data-snark-counter="reference" data-snark-number="(\d+)">""")
            .findAll(static).map { it.groupValues[1].toInt() }.toList()
        assertEquals((1..12).toList(), entries, "Bibliography entries")
        assertTrue("""<a class="snark-cite-ref" href="#ref-spivey1992">[1]</a>""" in static)
    }
}
