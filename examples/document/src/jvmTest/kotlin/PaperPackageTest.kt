package center.sciprog.snark.documents

import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.text.PDFTextStripper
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
import space.kscience.snark.html.document.Severity
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.jats.writeJats
import space.kscience.snark.pdf.ChromiumPdfExporter
import space.kscience.snark.pdf.PdfRequest
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import space.kscience.snark.pkg.renderOptions
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals

// LLM generated code: the acceptance test of the paper package (R1-14 T2)

/**
 * The paper for MDPI Technologies builds under the journal profile without errors, and its numbered statements,
 * figures and tables have the same numbers in HTML, JATS and PDF. The HTML and JATS part runs everywhere; the PDF part
 * needs Chrome, Chromium or Edge and is skipped without one.
 */
class PaperPackageTest {

    @Test
    @Tag("external")
    fun numbersOfThePaperAgreeInEveryFormat(@TempDir directory: Path) = runBlocking<Unit> {
        val context = Context { plugin(SnarkHtml); examplePlugins(renderDiagrams = false) }
        val pkg = context.request(SnarkHtml).readPackage(Path("../packages/snark-model"))
        val profile = pkg.findProfile(explicit = Path("../profiles/mdpi-technologies"), userProfiles = null).profile
        val document = ExportPageContext(context, Name.EMPTY)
            .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(profile))
        assertEquals(emptyList(), document.diagnostics.filter { it.severity == Severity.ERROR })

        // HTML: the numbers of the manuscript
        val prefixes = mapOf(
            "definition" to "Definition", "proposition" to "Proposition", "corollary" to "Corollary",
            "assumption" to "Assumption", "figure" to "Figure", "table" to "Table",
        )
        val counts = mapOf("definition" to 13, "proposition" to 5, "corollary" to 2, "assumption" to 1, "figure" to 3, "table" to 6)
        counts.forEach { (counter, count) ->
            assertEquals((1..count).map { it.toString() }, document.labels.byCounter(counter).map { it.number }, counter)
        }
        assertEquals(89, document.bibliography.size)
        // the MDPI style prints the DOI of a journal article itself, so no second DOI link follows it
        val first = document.body.selectFirst("li#ref-rosenthal1979")!!
        assertEquals(
            "Rosenthal, R. The File Drawer Problem and Tolerance for Null Results. Psychol. Bull. 1979, 86, 638–641, " +
                "doi:10.1037/0033-2909.86.3.638.",
            first.selectFirst(".snark-bib-entry")!!.text(),
        )
        assertEquals(null, first.selectFirst("a.snark-doi"))

        // JATS: the label of each object is its number
        val jats = directory.resolve("article.xml")
        assertEquals(emptyList(), writeJats(document, pkg, profile, jats))
        val ids = Jsoup.parse(jats.readText(), "", Parser.xmlParser()).select("[id]").associateBy { it.id() }
        document.labels.labels.values.forEach { label ->
            assertEquals(label.number, ids[label.key]?.selectFirst("> label")?.text(), "JATS label of ${label.key}")
        }

        // PDF: a numbered item is printed with the numbers of its labels only; a caption has a no-break space
        val browser = ChromiumPdfExporter.find()
        assumeTrue(browser != null, "No Chrome, Chromium or Edge: the PDF part is skipped")
        val pdf = directory.resolve("article.pdf")
        assertEquals(emptyList(), ChromiumPdfExporter(browser!!).export(PdfRequest(document, pkg, profile), pdf))
        val text = Loader.loadPDF(pdf.toFile()).use { PDFTextStripper().getText(it) }
        prefixes.forEach { (counter, prefix) ->
            val printed = Regex("""\b$prefix[\s ]+(\d+)\b""").findAll(text).map { it.groupValues[1] }.toSortedSet(compareBy { it.toInt() })
            assertEquals((1..counts.getValue(counter)).map { it.toString() }, printed.toList(), "PDF numbers of $counter")
        }
    }
}
