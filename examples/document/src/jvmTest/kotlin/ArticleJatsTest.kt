package center.sciprog.snark.documents

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.names.Name
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.jats.writeJats
import space.kscience.snark.pandoc.Pandoc
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import space.kscience.snark.pkg.renderOptions
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: the JATS conformance test of R0-09 T8

/** The JATS of the example article agrees with its HTML. Needs Pandoc (formulas). */
class ArticleJatsTest {

    @Test
    @Tag("external")
    fun theJatsOfTheArticleAgreesWithItsLabels(@TempDir directory: Path) = runBlocking<Unit> {
        assumeTrue(Pandoc.isAvailable(Path("../../snark-pandoc/pandoc").toAbsolutePath().normalize()), "Pandoc is not installed")
        val context = Context { plugin(SnarkHtml); examplePlugins(renderDiagrams = false) }
        val pkg = context.request(SnarkHtml).readPackage(dataDirectory.resolve("article"))
        val profile = pkg.findProfile(userProfiles = null).profile
        val document: ResolvedDocument = ExportPageContext(context, Name.EMPTY)
            .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(profile))

        val target = directory.resolve("article.xml")
        val diagnostics = writeJats(document, pkg, profile, target)
        // valid by the schema; nothing of the article is lost; the only unresolved references are the known
        // dangling section references of the article (5 ref.unknown of R0-01)
        assertEquals(emptyList(), diagnostics.filter { it.code != "jats.xref.unresolved" }, diagnostics.joinToString("\n"))
        val unknown = document.diagnostics.count { it.code == "ref.unknown" }
        assertEquals(unknown, diagnostics.size, diagnostics.joinToString("\n"))

        val xml = Jsoup.parse(target.readText(), "", Parser.xmlParser())
        val ids = xml.select("[id]").associateBy { it.id() }

        // every xref leads to an element of the article
        xml.select("xref[rid]").forEach { xref ->
            xref.attr("rid").split(' ').forEach { assertTrue(it in ids, "xref to '$it' has no target") }
        }
        // the ids of the labelled objects are the keys of the label index; affiliations and artifacts have their own
        val objectIds = ids.keys.filterNot { it.startsWith("aff-") || it.startsWith("artifact-") }.toSet()
        assertEquals(document.labels.labels.keys, objectIds)
        // the label of each object is its number
        document.labels.labels.values.forEach { label ->
            assertEquals(label.number, ids.getValue(label.key).selectFirst("> label")?.text(), "label of ${label.key}")
        }
        // each citation has the text of its entry in the HTML
        assertEquals(document.bibliography.size, xml.select("ref-list > ref").size)
        document.bibliography.forEach { entry ->
            val html = document.body.getElementById("ref-${entry.key}")!!.selectFirst(".snark-bib-entry")!!.text()
            assertEquals(html, ids.getValue("ref-${entry.key}").selectFirst("mixed-citation")!!.text())
        }
        assertEquals(387, xml.select("mml|math").size)

        // two builds give the same bytes
        val again = directory.resolve("again.xml")
        writeJats(document, pkg, profile, again)
        assertContentEquals(target.readBytes(), again.readBytes())
    }
}
