package space.kscience.snark.cli

import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.math.SnarkMath
import space.kscience.snark.check.SnarkCheck
import space.kscience.dataforge.context.PluginTag
import java.nio.file.Path
import kotlin.io.path.Path
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.snark.agents.SnarkAgents
import kotlin.io.path.isRegularFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the snark command line (R0-10 T1, T3)
class SnarkCliTest {

    private fun run(vararg args: String): Triple<Int, String, String> {
        val out = StringBuilder()
        val err = StringBuilder()
        val code = runSnark(args.toList(), { out.append(it) }, { err.append(it) })
        return Triple(code, out.toString(), err.toString())
    }

    @Test
    fun versionHelpAndWrongArguments() {
        val (code, out) = run("--version")
        assertEquals(ExitCode.OK, code)
        assertTrue(SNARK_VERSION.isNotEmpty() && out.trim() == "snark version $SNARK_VERSION", out)

        assertEquals(ExitCode.OK, run("--help").first)
        assertTrue("--version" in run("--help").second)

        val (wrong, _, error) = run("--no-such-option")
        assertEquals(ExitCode.USAGE, wrong)
        assertTrue("--no-such-option" in error, error)
    }

    @Test
    fun buildWritesTheFormatsAndReportsErrors(@TempDir out: Path) {
        // without the math plugin formulas stay TeX, so no Pandoc is needed
        val context = { Context { plugin(SnarkHtml); plugin(SnarkCite); plugin(SnarkAgents) } }
        fun build(vararg args: String, options: List<String> = emptyList()): Triple<Int, String, String> {
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            val code = runSnark(options + listOf("build", "../examples/document/data/article", "--out", out.toString()) + args, { stdout.append(it) }, { stderr.append(it) }, context)
            return Triple(code, stdout.toString(), stderr.toString())
        }

        assertEquals(ExitCode.USAGE, build("--format", "docx").first)

        // the five known dangling section references are errors of a strict build; the files are built anyway
        val (strict, summary, errors) = build("--format", "html,jats", "--profile", "../examples/profiles/snark-journal-se")
        assertEquals(ExitCode.ERRORS, strict)
        assertEquals(5, Regex("""^error ref.unknown""", RegexOption.MULTILINE).findAll(errors).count(), errors)
        assertTrue("5 errors" in summary, summary)
        assertTrue(out.resolve("html/index.html").isRegularFile() && out.resolve("article.xml").isRegularFile())
        assertTrue(out.resolve("build-manifest.json").isRegularFile() && out.resolve("MANIFEST.sha256").isRegularFile())

        // without strict mode they are warnings, which `--quiet` does not print
        val (lenient, _, warnings) = build("--format", "html", "--no-strict", options = listOf("--quiet"))
        assertEquals(ExitCode.OK, lenient)
        assertEquals("", warnings)
    }

    @Test
    fun theContextHasThePluginsOfAPackageBuild() {
        val context = snarkContext(Path("build/snark-home"))
        listOf(SnarkHtml.tag, SnarkCite.tag, SnarkMath.tag, SnarkCheck.tag, SnarkAgents.tag).forEach { tag: PluginTag ->
            assertTrue(context.plugins.find(true) { it.tag == tag } != null, "plugin ${tag.name}")
        }
    }
}
