package space.kscience.snark.pdf

import org.apache.pdfbox.Loader
import org.apache.pdfbox.pdmodel.PDDocument
import org.apache.pdfbox.pdmodel.PDPage
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import java.util.Calendar
import java.util.TimeZone
import kotlin.io.path.readBytes
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// LLM generated code: test of the PDF metadata (R0-08 T5)
class PdfMetadataTest {

    /** A PDF as an engine writes it: the time of the build as its date, its own title and producer. */
    private fun enginePdf(file: Path, created: Long) {
        PDDocument().use { pdf ->
            pdf.addPage(PDPage())
            pdf.documentInformation.title = "print.html"
            pdf.documentInformation.producer = "Skia/PDF m157"
            pdf.documentInformation.creationDate = Calendar.getInstance().apply { timeInMillis = created }
            pdf.save(file.toFile())
        }
    }

    private val manifest = """
        id: meta-2026
        language: ru
        date: "2026-11-17"
        title: { ru: "Ленивые деревья", en: "Lazy trees" }
        abstract: { ru: "Аннотация.", en: "Abstract." }
        keywords: { ru: [деревья, метаданные] }
        contributors:
          - name: Ivanov I. I.
          - name: { ru: "Петров П. П.", en: Petrov P. P. }
        fragments:
          - { type: data, name: body }
    """.trimIndent()

    @Test
    fun metadataComesFromTheManifestAndTheBuildTimeIsGone(@TempDir root: Path) {
        val request = pdfRequest(root.resolve("request"), "<p>Text</p>", manifest)
        val first = root.resolve("first.pdf").also { enginePdf(it, 1_700_000_000_000) }
        val second = root.resolve("second.pdf").also { enginePdf(it, 1_800_000_000_000) }
        assertEquals(emptyList(), writePdfMetadata(first, request))
        writePdfMetadata(second, request)

        // two builds at different times give the same file
        assertContentEquals(first.readBytes(), second.readBytes())

        Loader.loadPDF(first.toFile()).use { pdf ->
            val info = pdf.documentInformation
            assertEquals("Ленивые деревья", info.title)
            assertEquals("Ivanov I. I.; Петров П. П.", info.author)
            assertEquals("Аннотация.", info.subject)
            assertEquals("деревья, метаданные", info.keywords)
            assertEquals("Skia/PDF m157", info.producer)
            val date = info.creationDate.apply { timeZone = TimeZone.getTimeZone("UTC") }
            assertEquals(listOf(2026, Calendar.NOVEMBER, 17), listOf(date.get(Calendar.YEAR), date.get(Calendar.MONTH), date.get(Calendar.DAY_OF_MONTH)))
            assertEquals("ru", pdf.documentCatalog.language)
            val xmp = pdf.documentCatalog.metadata.toByteArray().decodeToString()
            assertTrue("<xmp:CreateDate>2026-11-17</xmp:CreateDate>" in xmp && "Ленивые деревья" in xmp, xmp)
        }

        // a manifest without a valid date gives a PDF without a date, and says why
        val undated = pdfRequest(root.resolve("undated"), "<p>Text</p>", manifest.replace("\"2026-11-17\"", "\"17.11.2026\""))
        val third = root.resolve("third.pdf").also { enginePdf(it, 1_700_000_000_000) }
        assertEquals(listOf("pdf.metadata"), writePdfMetadata(third, undated).map { it.code })
        Loader.loadPDF(third.toFile()).use { pdf -> assertNull(pdf.documentInformation.creationDate) }
    }
}
