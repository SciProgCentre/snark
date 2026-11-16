package space.kscience.snark.math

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
        assertContains(assertIs<MathResult.Failed>(results[32]).message, "unexpected")

        // the same input gives the same output
        assertEquals(results, renderer.render(sources + quoted + unknown + unclosed))
    }

    @Test
    fun brokenBatchIsRenderedFormulaByFormula() = runBlocking<Unit> {
        val calls = ArrayList<String>()
        // loses a paragraph of a batch with `b`; fails on `c` alone
        val renderer = PandocMathRenderer(version = { "test" }) { native ->
            calls += native
            val formulas = Regex("Math (\\w+) \"(.*)\"").findAll(native).map { it.groupValues[2] }.toList()
            if (formulas == listOf("c")) error("Pandoc failed: out of memory")
            PandocOutput(
                html = formulas.filter { it != "b" || formulas.size == 1 }.joinToString("\n") {
                    "<p><math display=\"inline\" xmlns=\"http://www.w3.org/1998/Math/MathML\"><semantics>" +
                            "<mi>$it</mi><annotation encoding=\"application/x-tex\">$it</annotation></semantics></math></p>"
                },
                log = ""
            )
        }
        assertEquals("pandoc-test", renderer.id)

        val results = renderer.render(listOf("a", "b", "c\\\"").map { MathSource(it.take(1), display = false) })

        assertEquals(
            listOf(MathResult.Ok("<mi>a</mi>"), MathResult.Ok("<mi>b</mi>"), MathResult.Failed("Pandoc failed: out of memory")),
            results
        )
        assertEquals(4, calls.size)
        assertEquals("[Para [Math InlineMath \"a\"],\nPara [Math InlineMath \"b\"],\nPara [Math InlineMath \"c\"]]\n", calls[0])
    }
}
