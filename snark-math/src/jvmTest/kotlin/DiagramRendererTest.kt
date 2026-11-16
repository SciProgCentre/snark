package space.kscience.snark.math

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import kotlin.io.path.createFile
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiagramRendererTest {

    /** A flowchart in the form Mermaid 11 writes it, with a time-based root id and a random clip-path id. */
    private val sample = javaClass.getResource("/mermaid-sample.svg")!!.readText()

    @Test
    fun normalizedSvgDoesNotDependOnRandomIds() {
        val rootId = "diagram-" + DiagramRenderer.key("flowchart LR\n  A --> B")
        assertEquals(16, DiagramRenderer.key("x").length)

        val svg = normalizeSvg(sample, rootId)
        // another build: other random parts, the same file
        val other = sample.replace("1731772800123", "1731772899999").replace("0.8137405", "0.1234567")
        assertEquals(svg, normalizeSvg(other, rootId))
        assertEquals(svg, normalizeSvg(svg, rootId))
        assertFalse("1731772800123" in svg || "0.8137405" in svg, svg)

        // ids are numbered in document order, and every reference points to an id of the file
        val document = Jsoup.parse(svg, "", Parser.xmlParser())
        val ids = document.select("[id]").map { it.id() }
        assertEquals(listOf(rootId) + (1..7).map { "$rootId-$it" }, ids)
        val references = Regex("""#($rootId[\w.-]*)""").findAll(svg).map { it.groupValues[1] }.toSet()
        assertEquals(setOf(rootId, "$rootId-3", "$rootId-4", "$rootId-6"), references)
        assertEquals("url(#$rootId-4)", document.selectFirst("g.root")!!.attr("clip-path"))
        assertEquals("$rootId-1", document.selectFirst("svg")!!.attr("aria-labelledby"))
        assertContains(document.selectFirst("style")!!.data() + document.selectFirst("style")!!.text(), "#$rootId .node rect")
        // text is not changed, the attributes of the root are kept
        assertContains(svg, "<text>intro #1</text>")
        assertContains(svg, "viewBox=\"-8 -8 214 70\"")
    }

    @Test
    fun mmdcIsFoundOnThePath(@TempDir directory: Path) {
        assertNull(MmdcDiagramRenderer.findOnPath(directory.toString()))
        val name = if (File.separatorChar == '\\') "mmdc.cmd" else "mmdc"
        val mmdc = directory.resolve(name).createFile().also { it.toFile().setExecutable(true) }
        assertEquals(mmdc, MmdcDiagramRenderer.findOnPath("\"missing\"${File.pathSeparator}$directory"))
    }

    /** Needs `mmdc` on the `PATH`; skipped without it. */
    @Test
    @Tag("external")
    fun mmdcDrawsTheSameSvgTwice() = runBlocking<Unit> {
        val mmdc = MmdcDiagramRenderer.findOnPath()
        assumeTrue(mmdc != null, "mmdc (mermaid-cli) is not on the PATH")
        val renderer = MmdcDiagramRenderer(mmdc!!, Path.of("../examples/profiles/snark-journal-se/theme/mermaid.json"))
        assertTrue(renderer.id.startsWith("mmdc-"), renderer.id)

        val source = "flowchart LR\n  A[chapters] --> B[intro]"
        val first = assertIs<DiagramResult.Ok>(renderer.render(source)).svg
        assertEquals(first, assertIs<DiagramResult.Ok>(renderer.render(source)).svg)
        assertContains(first, "id=\"diagram-${DiagramRenderer.key(source)}\"")
        assertContains(first, "#589885")

        assertIs<DiagramResult.Failed>(renderer.render("flowchart LR\n  A -->"))
    }
}
