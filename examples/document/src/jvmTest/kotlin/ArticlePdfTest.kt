package center.sciprog.snark.documents

import kotlinx.coroutines.runBlocking
import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.interactive.action.PDActionGoTo
import org.apache.pdfbox.pdmodel.interactive.annotation.PDAnnotationLink
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDDestination
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDNamedDestination
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import org.apache.pdfbox.pdmodel.interactive.documentnavigation.outline.PDOutlineNode
import org.apache.pdfbox.text.PDFTextStripper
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
import space.kscience.snark.pandoc.Pandoc
import space.kscience.snark.pdf.ChromiumPdfExporter
import space.kscience.snark.pdf.PdfRequest
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import space.kscience.snark.pkg.renderOptions
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: the PDF agreement test of R0-08 T6

/**
 * The PDF of the example article has the numbers and references of its HTML. Needs Pandoc (formulas) and Chrome,
 * Chromium or Edge (printing).
 */
class ArticlePdfTest {

    /** Text without whitespace: lines and words are broken differently in a PDF. */
    private fun String.compact() = replace(Regex("""\s+"""), "")

    private fun titles(node: PDOutlineNode): List<String> = node.children().flatMap { listOf(it.title) + titles(it) }

    /** The page a link leads to, or `null` if its destination does not exist. */
    private fun PDDocument.target(destination: PDDestination?): Any? = when (destination) {
        is PDPageDestination -> destination.page ?: destination.pageNumber.takeIf { it >= 0 }
        is PDNamedDestination -> documentCatalog.findNamedDestinationPage(destination)?.page
        else -> null
    }

    @Test
    @Tag("external")
    fun numbersAndReferencesOfThePdfAreThoseOfTheHtml(@TempDir directory: Path) = runBlocking<Unit> {
        assumeTrue(Pandoc.isAvailable(Path("../../snark-pandoc/pandoc").toAbsolutePath().normalize()), "Pandoc is not installed")
        val browser = ChromiumPdfExporter.find()
        assumeTrue(browser != null, "No Chrome, Chromium or Edge")

        val context = Context { plugin(SnarkHtml); examplePlugins(renderDiagrams = false) }
        val pkg = context.request(SnarkHtml).readPackage(dataDirectory.resolve("article"))
        val profile = pkg.findProfile(userProfiles = null).profile
        val document: ResolvedDocument = ExportPageContext(context, Name.EMPTY)
            .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(profile))
        val exporter = ChromiumPdfExporter(browser)
        val first = directory.resolve("first.pdf")
        assertEquals(emptyList(), exporter.export(PdfRequest(document, pkg, profile), first))

        Loader.loadPDF(first.toFile()).use { pdf ->
            val text = PDFTextStripper().getText(pdf)
            val compact = text.compact()

            // captions: the numbers in the PDF are exactly the numbers of the labels
            mapOf("figure" to "Рисунок", "table" to "Таблица", "listing" to "Листинг").forEach { (counter, prefix) ->
                val numbers = document.labels.byCounter(counter).map { it.number }.toSet()
                val printed = Regex("""$prefix\s+(\d+)\.""").findAll(text).map { it.groupValues[1] }.toSet()
                assertEquals(numbers, printed, "$counter captions")
            }
            assertEquals(3, document.labels.byCounter("figure").size)
            // equations: every number is printed beside its formula
            document.labels.byCounter("equation").forEach { label -> assertTrue("(${label.number})" in compact, "equation ${label.number}") }

            // bookmarks are the title of the title block, then the headings of the body with their numbers
            val headings = listOfNotNull(pkg.descriptor.title?.resolve(pkg.descriptor.language)?.compact()) +
                    document.body.select("h2, h3, h4").map { it.text().compact() }
            assertEquals(headings, titles(pdf.documentCatalog.documentOutline).map { it.compact() })

            // every internal link is a link annotation that leads to a page
            val links = pdf.pages.flatMap { page -> page.annotations.filterIsInstance<PDAnnotationLink>() }
            val internal = links.filter { it.destination != null || it.action is PDActionGoTo }
            assertTrue(internal.size >= document.body.select("a.snark-ref[href^=#]").count { it.attr("href").length > 1 && document.body.getElementById(it.attr("href").drop(1)) != null })
            internal.forEach { link ->
                val destination = link.destination ?: (link.action as PDActionGoTo).destination
                assertTrue(pdf.target(destination) != null, "a link leads nowhere: $destination")
            }
        }

        // a second build gives the same file once the ids of Chromium's structure tree are normalized
        val second = directory.resolve("second.pdf")
        exporter.export(PdfRequest(document, pkg, profile), second)
        fun normalized(file: Path) = file.readBytes().toString(Charsets.ISO_8859_1).replace(Regex("""\(node\d+\)"""), "(node)")
        assertEquals(normalized(first), normalized(second))
    }
}
