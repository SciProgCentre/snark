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
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlinx.serialization.json.Json
import space.kscience.snark.check.CheckReportData
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the snark command line (R0-10 T1, T3, T4)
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
    fun checkReportsTheBrokenPackagesOfTheCheckCatalog(@TempDir reports: Path) {
        val context = { Context { plugin(SnarkHtml); plugin(SnarkCite); plugin(SnarkAgents) } }
        val root = Path("../snark-check/src/jvmTest/resources/broken")
        val packages = root.listDirectoryEntries().filter { it.isDirectory() && it.name != "profile" }.sorted()
        assertEquals(10, packages.size)
        val codes = packages.map { directory ->
            val report = reports.resolve(directory.name)
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            val code = runSnark(
                listOf("check", directory.toString(), "--offline", "--profile", root.resolve("profile").toString(), "--report", report.toString()),
                { stdout.append(it) }, { stderr.append(it) }, context,
            )
            // the JSON report has the results the check catalog gives for the package
            val data = Json.decodeFromString(CheckReportData.serializer(), report.resolve(JSON_REPORT).readText())
            val expected = directory.resolve("expected.txt").readLines().filter { it.isNotBlank() }.sorted()
            assertEquals(expected, data.results.filter { it.severity != "not_run" }.map { "${it.check} ${it.code}" }.sorted(), directory.name)
            assertTrue(report.resolve(HTML_REPORT).isRegularFile(), directory.name)

            // the console has every error with its hint and the summary; the exit code tells whether there are errors
            val errors = data.summary["error"] ?: 0
            assertEquals(errors, Regex("""^error """, RegexOption.MULTILINE).findAll(stderr).count(), directory.name)
            assertEquals(errors, Regex("""^  hint: """, RegexOption.MULTILINE).findAll(stderr).count() -
                    Regex("""^warning """, RegexOption.MULTILINE).findAll(stderr).count(), directory.name)
            assertTrue("Checked ${data.packageId}: $errors errors" in stdout, stdout.toString())
            assertEquals(if (errors > 0) ExitCode.ERRORS else ExitCode.OK, code, directory.name)
            code
        }
        // the broken packages give both exit codes
        assertEquals(setOf(ExitCode.OK, ExitCode.ERRORS), codes.toSet())
    }

    @Test
    fun theContextHasThePluginsOfAPackageBuild() {
        val context = snarkContext(Path("build/snark-home"))
        listOf(SnarkHtml.tag, SnarkCite.tag, SnarkMath.tag, SnarkCheck.tag, SnarkAgents.tag).forEach { tag: PluginTag ->
            assertTrue(context.plugins.find(true) { it.tag == tag } != null, "plugin ${tag.name}")
        }
    }
}
