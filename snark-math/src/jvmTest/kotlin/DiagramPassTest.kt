package space.kscience.snark.math

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.LabelIndex
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the diagram pass (R0-05 T5)
class DiagramPassTest {

    private class StubRenderer : DiagramRenderer {
        override val id: String = "stub"
        override val language: String = "mermaid"
        val sources = ArrayList<String>()

        override suspend fun render(source: String): DiagramResult {
            sources += source
            return DiagramResult.Ok("<svg>${source.length}</svg>")
        }
    }

    private val drawn = "graph LR\n  a --> b"

    // a raw block keeps its line breaks as HTML, as Mermaid reads it in a browser
    private val raw = "flowchart TB\n  x[\"one<br/>two & three\"]"

    private val body = "<pre><code class=\"language-mermaid\">$drawn\n</code></pre>\n" + """
        <figure><pre class="mermaid">
          flowchart TB
            x["one<br/>two &amp; three"]
        </pre><figcaption>Figure 1. Flow</figcaption></figure>
    """.trimIndent()

    private fun document(packageRoot: Path) = ResolvedDocument(
        descriptor = DocumentDescriptor.empty(),
        meta = Meta { DiagramPass.PACKAGE_ROOT_KEY put packageRoot.toString() },
        bodyHtml = body,
        labels = LabelIndex(emptyMap()),
        references = emptyList(),
        assets = emptyMap(),
        diagnostics = emptyList(),
    )

    @Test
    fun existingFilesAreUsedAndMissingOnesAreDrawn(@TempDir root: Path) = runBlocking<Unit> {
        val generated = root.resolve(DiagramPass.DIRECTORY).createDirectories()
        generated.resolve(DiagramRenderer.key(drawn) + ".svg").writeText("<svg>committed</svg>")
        generated.resolve("0000000000000000.svg").writeText("<svg/>")
        val renderer = StubRenderer()

        val result = DiagramPass(listOf(renderer)).apply(document(root))

        // only the diagram without a file is drawn, and its file is written into the package
        assertEquals(listOf(raw), renderer.sources)
        val rawPath = "${DiagramPass.DIRECTORY}/${DiagramRenderer.key(raw)}.svg"
        assertEquals("<svg>${raw.length}</svg>", root.resolve(rawPath).readText())
        assertTrue(rawPath in result.assets)

        val figures = Jsoup.parseBodyFragment(result.bodyHtml).select("figure.snark-diagram")
        assertEquals(2, figures.size)
        assertEquals("${DiagramPass.DIRECTORY}/${DiagramRenderer.key(drawn)}.svg", figures[0].selectFirst("img")!!.attr("src"))
        assertEquals(drawn, figures[0].selectFirst("details.snark-diagram-source code")!!.wholeText())
        // the block inside a captioned figure keeps the figure and takes its caption as the text of the image
        assertEquals("Figure 1. Flow", figures[1].selectFirst("img")!!.attr("alt"))
        assertEquals("figure", figures[1].parent()!!.normalName())

        assertEquals(listOf("diagram.orphan"), result.diagnostics.map { it.code })
        assertEquals(Severity.INFO, result.diagnostics.single().severity)

        // a second pass and a build that reads the written file change nothing
        assertEquals(result.bodyHtml, DiagramPass(listOf(renderer)).apply(result).bodyHtml)
        assertEquals(result.bodyHtml, DiagramPass().apply(document(root)).bodyHtml)
        assertEquals(1, renderer.sources.size)
    }

    @Test
    fun aDiagramWithoutFileAndRendererIsReported(@TempDir root: Path) = runBlocking<Unit> {
        val result = DiagramPass(strict = true).apply(document(root))

        assertEquals(listOf("diagram.missing", "diagram.missing"), result.diagnostics.map { it.code })
        assertTrue(result.diagnostics.all { it.severity == Severity.ERROR })
        assertTrue(Jsoup.parseBodyFragment(result.bodyHtml).select("figure.snark-diagram").isEmpty())
    }
}
