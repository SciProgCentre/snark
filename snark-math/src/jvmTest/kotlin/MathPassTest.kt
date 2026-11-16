package space.kscience.snark.math

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.RenderOptions
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.html.parseDirectory
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MathPassTest {

    /** Writes TeX as one `mtext`, `a+b` as two elements; fails on `\bad`. */
    private class StubRenderer : MathRenderer {
        override val id: String = "stub"
        val batches = ArrayList<List<MathSource>>()

        override suspend fun render(sources: List<MathSource>): List<MathResult> {
            batches += sources
            return sources.map {
                when (it.tex) {
                    "\\bad" -> MathResult.Failed("unexpected control sequence \\bad")
                    "a+b" -> MathResult.Ok("<mi>a</mi><mo>+</mo><mi>b</mi>")
                    else -> MathResult.Ok("<mtext>${it.tex.replace("&", "&amp;").replace("<", "&lt;")}</mtext>")
                }
            }
        }
    }

    private val markdown = """
        See ${'$'}{ref("eq-one")} and ${'$'}a < b${'$'}, ${'$'}a+b${'$'}.

        ${'$'}${'$'}
        x = 1 \tag{${'$'}{label("equation", "eq-one")}}
        ${'$'}${'$'}

        Broken ${'$'}\bad${'$'}.
    """.trimIndent()

    private fun render(directory: Path, pass: MathPass): ResolvedDocument {
        val root = directory.resolve("doc").createDirectories()
        root.resolve("document.yaml").writeText("fragments:\n  - { type: data, name: body }\n")
        root.resolve("body.md").writeText(markdown)
        val context = Context { plugin(SnarkHtml) }
        val data = context.request(SnarkHtml).parseDirectory(directory)
        // the rule of a journal profile
        val meta = Meta { "numbering.counters.equation.format" put "({n})" }
        return runBlocking {
            val descriptor = DocumentDescriptor.read(data["doc.document"]!!.await() as Meta)
            ExportPageContext(context, "doc".asName())
                .renderDocument(data, "doc".asName(), descriptor, RenderOptions(passes = listOf(pass), meta = meta))
        }
    }

    @Test
    fun formulasBecomeMathmlAndEquationsKeepTheirNumbers(@TempDir directory: Path) = runBlocking<Unit> {
        val renderer = StubRenderer()
        val cache = MathCache.of(directory.resolve("package"))
        val document = render(directory, MathPass(renderer, cache))

        // all formulas in one batch, the label and its \tag{} taken out of the TeX
        assertEquals(
            listOf(MathSource("a < b", false), MathSource("a+b", false), MathSource("x = 1", true), MathSource("\\bad", false)),
            renderer.batches.single()
        )
        assertContains(
            document.bodyHtml,
            "<span class=\"math math-inline\"><math xmlns=\"http://www.w3.org/1998/Math/MathML\" display=\"inline\">" +
                    "<semantics><mtext>a &lt; b</mtext><annotation encoding=\"application/x-tex\">a &lt; b</annotation>" +
                    "</semantics></math></span>"
        )
        // several elements are one row inside `semantics`
        assertEquals("mrow", document.body.select("span.math-inline > math > semantics")[1].child(0).normalName())

        // the labelled formula has the id and the number in the format of the profile; the reference still points to it
        val equation = document.body.selectFirst("div.snark-equation")!!
        assertEquals("math math-block snark-equation", equation.className())
        assertEquals("eq-one", equation.id())
        assertEquals("block", equation.selectFirst("math")!!.attr("display"))
        val number = equation.selectFirst("span.snark-equation-number > a.snark-label")!!
        assertEquals("(1)", number.text())
        assertEquals("#eq-one", number.attr("href"))
        assertEquals("", number.id())
        assertEquals("1", number.attr("data-snark-number"))
        assertEquals(equation, document.ownerOf(document.labels["eq-one"]!!))
        assertEquals("#eq-one", document.body.selectFirst("p a[href=#eq-one]")!!.attr("href"))

        // a formula that can't be rendered stays as TeX and is reported with the fragment
        assertEquals("\\bad", document.body.selectFirst("span.math-inline > code.math-error")!!.text())
        val diagnostic = document.diagnostics.single { it.code == "math.render" }
        assertEquals(Severity.WARNING to "doc.body", diagnostic.severity to diagnostic.location?.fragment)

        // a second pass changes nothing; another build takes the formulas from the cache
        assertEquals(document.bodyHtml, MathPass(renderer, cache).apply(document).bodyHtml)
        val strict = render(directory, MathPass(renderer, cache, strict = true))
        assertEquals(listOf(MathSource("\\bad", false)), renderer.batches.last())
        assertEquals(document.bodyHtml, strict.bodyHtml)
        assertEquals(Severity.ERROR, strict.diagnostics.single { it.code == "math.render" }.severity)
        assertNull(document.body.selectFirst(".math:not(:has(math, code.math-error))"))
    }
}
