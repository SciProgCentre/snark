package space.kscience.snark.math

import io.heapy.kotmark.ext.math.InlineMath
import io.heapy.kotmark.ext.math.MathBlock
import io.heapy.kotmark.ext.math.math
import io.heapy.kotmark.extensions
import io.heapy.kotmark.node.AbstractVisitor
import io.heapy.kotmark.node.CustomBlock
import io.heapy.kotmark.node.CustomNode
import io.heapy.kotmark.parser.parser
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import space.kscience.snark.pandoc.Pandoc
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class PandocMathRendererTest {

    /** Pandoc on the `PATH`, or the one installed by the tests of `snark-pandoc`. */
    private val pandocPath: Path = Path("../snark-pandoc/pandoc").toAbsolutePath().normalize()

    /** Needs Pandoc; skipped without it, so the build never downloads it. */
    @Test
    @Tag("external")
    fun articleFormulasBecomeMathml() = runBlocking<Unit> {
        assumeTrue(Pandoc.isAvailable(pandocPath), "Pandoc is not installed: put it on the PATH or into $pandocPath")
        val renderer = PandocMathRenderer(pandocPath)
        assertTrue(Regex("""pandoc-\d+(\.\d+)+""").matches(renderer.id), renderer.id)

        // 29 formulas of the example article and a matrix
        val sources = javaClass.getResource("/formulas.tsv")!!.readText().lines().filter { it.isNotBlank() }.map {
            MathSource(it.substringAfter('\t'), display = it.startsWith("D"))
        }
        assertEquals(30, sources.size)
        // a formula with a dollar sign, quotes and a line break, and two that TeX can't read
        val quoted = MathSource("\\text{цена \\\$5 и \"x\"}\n< y", display = true)
        val unknown = MathSource("\\unknowncommand{x}", display = false)
        val unclosed = MathSource("\\frac{a}{", display = true)

        val results = renderer.render(sources + quoted + unknown + unclosed)

        results.take(31).forEachIndexed { index, result ->
            assertIs<MathResult.Ok>(result, "formula ${index + 1}")
            assertTrue(result.mathml.startsWith("<m"), result.mathml)
            assertFalse("annotation" in result.mathml || "<math" in result.mathml, result.mathml)
        }
        val mathml = results.take(31).map { (it as MathResult.Ok).mathml }
        // cases with Cyrillic text, an operator name, a matrix in brackets
        assertContains(mathml[0], "<mtext mathvariant=\"normal\">не определено</mtext>")
        assertContains(mathml[0], "<mi mathvariant=\"normal\">dom</mi>")
        assertContains(mathml[3], "<mtable>")
        assertContains(mathml[3], "<msub><mi>a</mi><mn>11</mn></msub>")
        assertContains(mathml[30], "цена \$5 и &quot;x&quot;</mtext><mo>&lt;</mo>")

        assertContains(assertIs<MathResult.Failed>(results[31]).message, "unexpected")
        assertEquals(MathResult.Failed("The formula has unbalanced braces"), results[32])

        // the same input gives the same output
        assertEquals(results, renderer.render(sources + quoted + unknown + unclosed))
    }

    /** The formulas of a batch as kotmark reads them back. */
    private fun formulasOf(markdown: String): List<MathSource> {
        val formulas = ArrayList<MathSource>()
        parser { extensions(extensions { math() }) }.parse(markdown).accept(object : AbstractVisitor() {
            override fun visit(customBlock: CustomBlock) {
                if (customBlock is MathBlock) formulas += MathSource(customBlock.literal, display = true)
            }

            override fun visit(customNode: CustomNode) {
                if (customNode is InlineMath) formulas += MathSource(customNode.literal, display = false)
            }
        })
        return formulas
    }

    @Test
    fun brokenBatchIsRenderedFormulaByFormula() = runBlocking<Unit> {
        val calls = ArrayList<List<MathSource>>()
        // loses the paragraph of `b` in a batch; fails on `c` alone
        val renderer = PandocMathRenderer(version = { "test" }) { markdown ->
            val formulas = formulasOf(markdown).also { calls += it }
            if (formulas.map { it.tex } == listOf("c")) error("Pandoc failed: out of memory")
            PandocOutput(
                html = formulas.filter { it.tex != "b" || formulas.size == 1 }.joinToString("\n") {
                    "<p><math display=\"inline\" xmlns=\"http://www.w3.org/1998/Math/MathML\"><semantics>" +
                            "<mi>${it.tex.trim()}</mi><annotation encoding=\"application/x-tex\">${it.tex}</annotation>" +
                            "</semantics></math></p>"
                },
                log = ""
            )
        }
        assertEquals("pandoc-test", renderer.id)
        val price = MathSource("\\text{\\$5} \\$ x\n= y", display = true)
        val emptyLine = MathSource("a\n\nb", display = true)

        val results = renderer.render(
            listOf(MathSource("a", display = false), price, MathSource("b", false), emptyLine, MathSource("c", false))
        )

        assertEquals(
            listOf(
                MathResult.Ok("<mi>a</mi>"),
                MathResult.Ok("<mi>\\text{\\$5} \\$ x\n= y</mi>"),
                MathResult.Ok("<mi>b</mi>"),
                MathResult.Failed("The formula has an empty line"),
                MathResult.Failed("Pandoc failed: out of memory")
            ),
            results
        )
        // the batch is read back by kotmark as it was written; the formula with an empty line is not sent
        assertEquals(
            listOf(MathSource("a", false), price.copy(tex = price.tex + "\n"), MathSource("b", false), MathSource("c", false)),
            calls.first()
        )
        assertEquals(5, calls.size)
    }
}
