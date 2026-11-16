package space.kscience.snark.pdf

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// LLM generated code: tests of the Chromium PDF exporter (R0-08 T3)
class ChromiumPdfExporterTest {

    private val exe = if (File.separatorChar == '\\') ".exe" else ""

    @Test
    fun theBrowserIsFoundAndAMissingOneIsReported(@TempDir root: Path) = runBlocking<Unit> {
        val onPath = root.resolve("bin").createDirectories().resolve("msedge$exe").apply { writeText("") }
        val installed = root.resolve("Chrome/Application").createDirectories().resolve("chrome$exe").apply { writeText("") }
        root.resolve("Chrome/Application/131.0.6778.86").createDirectories()
        root.resolve("Chrome/Application/99.0.1.2").createDirectories()
        val variable = root.resolve("custom$exe").apply { writeText("") }
        listOf(onPath, installed, variable).forEach { it.toFile().setExecutable(true) }

        // the variable wins, then the PATH, then the usual places
        assertEquals(variable, ChromiumPdfExporter.find(mapOf("SNARK_CHROMIUM" to variable.toString(), "PATH" to root.resolve("bin").toString()), listOf(installed)))
        assertEquals(onPath, ChromiumPdfExporter.find(mapOf("PATH" to "\"not a dir\u0000\"${File.pathSeparator}${root.resolve("bin")}"), listOf(installed)))
        assertEquals(installed, ChromiumPdfExporter.find(emptyMap(), listOf(root.resolve("none"), installed)))
        assertNull(ChromiumPdfExporter.find(emptyMap(), emptyList()))
        // a variable that names no browser is not ignored silently
        assertNull(ChromiumPdfExporter.find(mapOf("SNARK_CHROMIUM" to root.resolve("none").toString()), listOf(installed)))

        assertEquals("157", ChromiumPdfExporter.majorVersion("Microsoft Edge 157.0.4341.60 "))
        assertEquals("131", ChromiumPdfExporter.majorVersion("Chromium 131.0.6778.85 built on Debian"))
        assertEquals("131", ChromiumPdfExporter.versionDirectory(installed))

        // without a browser the export gives one clear error instead of an exception
        val request = pdfRequest(root.resolve("request"), "<p>Text</p>")
        val missing = ChromiumPdfExporter(executable = null).export(request, root.resolve("out.pdf"))
        assertEquals(listOf("pdf.engine.missing"), missing.map { it.code })
        assertTrue("SNARK_CHROMIUM" in missing.single().hint!!)
        val archive = ChromiumPdfExporter(executable = installed)
        assertEquals(false, archive.supports(PdfVariant.ARCHIVE))
        assertEquals(listOf("pdf.variant"), archive.export(PdfRequest(request.document, request.pkg, request.profile, PdfVariant.ARCHIVE), root.resolve("a.pdf")).map { it.code })
    }

    /** Needs Chrome, Chromium or Edge; skipped without one. */
    @Test
    @Tag("external")
    fun aPdfIsPrinted(@TempDir root: Path) = runBlocking<Unit> {
        val browser = ChromiumPdfExporter.find()
        assumeTrue(browser != null, "No Chrome, Chromium or Edge")
        val exporter = ChromiumPdfExporter(browser)
        assertTrue(exporter.id.startsWith("chromium-"), exporter.id)
        val request = pdfRequest(root, "<h2 id=\"sec-a\">Раздел</h2><p>Формула <math><mi>x</mi><mo>=</mo><mn>1</mn></math>.</p>")
        val target = root.resolve("out/article.pdf")
        assertEquals(emptyList(), exporter.export(request, target))
        val pdf = target.readBytes().decodeToString(0, 1024)
        assertTrue(pdf.startsWith("%PDF-"), pdf.take(20))
        // the metadata comes from the manifest, not from the print HTML
        org.apache.pdfbox.Loader.loadPDF(target.toFile()).use { assertEquals("A test", it.documentInformation.title) }
    }
}
