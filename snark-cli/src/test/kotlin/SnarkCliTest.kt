package space.kscience.snark.cli

import space.kscience.snark.agents.snarkContext
import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.math.SnarkMath
import space.kscience.snark.check.SnarkCheck
import space.kscience.dataforge.context.PluginTag
import java.nio.file.Path
import kotlin.io.path.Path
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.snark.agents.BuildResult
import space.kscience.snark.agents.FileEventLog
import space.kscience.snark.agents.SnarkAgents
import space.kscience.snark.agents.GraphStats
import space.kscience.snark.agents.ObjectClosure
import space.kscience.snark.agents.TraceMetrics
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlinx.serialization.json.Json
import space.kscience.snark.check.BenchmarkDefect
import space.kscience.snark.check.CheckReportData
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the snark command line (R0-10 T1, T3, T4, T5; R0-11 T6, T7)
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
            val code = runSnark(options + listOf("build", "../examples/document/data/article", "--out", out.toString(), "--events", out.resolve("events.jsonl").toString()) + args, { stdout.append(it) }, { stderr.append(it) }, context)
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
    fun checkFindsTheOfflineDefectsOfTheBenchmarkPackages(@TempDir reports: Path) {
        val context = { Context { plugin(SnarkHtml); plugin(SnarkCite); plugin(SnarkAgents) } }
        val root = Path("../benchmarks")
        val packages = root.resolve("packages").listDirectoryEntries().filter { it.isDirectory() }.sorted()
        assertEquals(12, packages.size)
        val codes = packages.map { directory ->
            val report = reports.resolve(directory.name)
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            val code = runSnark(
                listOf("check", directory.toString(), "--offline", "--profile", root.resolve("profile").toString(), "--report", report.toString(), "--events", report.resolve("events.jsonl").toString()),
                { stdout.append(it) }, { stderr.append(it) }, context,
            )
            // the JSON report has exactly the defects of the package that are found offline
            val data = Json.decodeFromString(CheckReportData.serializer(), report.resolve(JSON_REPORT).readText())
            val expected = BenchmarkDefect.read(directory).filter { it.detectable == BenchmarkDefect.OFFLINE }
                .map { "${it.check} ${it.code}" }.sorted()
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
    fun initCreatesAPackageThatChecksAndBuilds(@TempDir directory: Path) {
        val context = { Context { plugin(SnarkHtml); plugin(SnarkCite); plugin(SnarkAgents) } }
        val profile = Path("../examples/profiles/snark-journal-se").toAbsolutePath().normalize().toString()
        fun snark(vararg args: String): Triple<Int, String, String> {
            val stdout = StringBuilder()
            val stderr = StringBuilder()
            val code = runSnark(args.toList(), { stdout.append(it) }, { stderr.append(it) }, context)
            return Triple(code, stdout.toString(), stderr.toString())
        }
        val root = directory.resolve("Quantum Notes")

        val (created, steps) = snark("init", root.toString(), "--profile", profile, "--lang", "en")
        assertEquals(ExitCode.OK, created)
        assertTrue("snark check" in steps && "snark build" in steps, steps)
        val manifest = root.resolve("document.yaml").readText()
        assertTrue("id: quantum-notes\n" in manifest && "profile: snark-journal-se\n" in manifest && "language: en\n" in manifest, manifest)
        assertTrue(manifest.startsWith("# "), "the comments of the template are kept")
        listOf(".gitignore", ".gitattributes", ".snarkignore", "sections/intro.md").forEach {
            assertTrue(root.resolve(it).isRegularFile(), it)
        }
        // a directory that is not empty is refused without --force
        assertEquals(ExitCode.USAGE, snark("init", root.toString(), "--profile", profile).first)

        // with --json the standard output is one document of the schema, and the messages go to the error stream
        val (forced, initJson, initMessages) = snark("init", root.toString(), "--profile", profile, "--force", "--id", "other", "--json")
        assertEquals(ExitCode.OK, forced)
        val initResult = Json.decodeFromString(InitResult.serializer(), initJson)
        assertEquals(1 to "other", initResult.schemaVersion to initResult.packageId)
        assertTrue("document.yaml" in initResult.files && "Next steps:" in initMessages)
        // the CI workflow of the template is copied, checks offline, builds and keeps build/snark, and is not a part
        // of the version
        val workflow = root.resolve(".github/workflows/snark.yml").readText()
        listOf("run: snark check . --offline", "run: snark build .", "path: build/snark/").forEach { assertContains(workflow, it) }
        assertTrue(initResult.files.none { it.startsWith(".github/") }, initResult.files.toString())

        // the template fills every required field with a placeholder, so no error is expected: the list is empty
        val expectedErrors = emptyList<String>()
        val (checked, checkJson) = snark("check", root.toString(), "--offline", "--profile", profile, "--json")
        assertEquals(ExitCode.OK, checked)
        val report = Json.decodeFromString(CheckReportData.serializer(), checkJson)
        assertEquals(expectedErrors, report.results.filter { it.severity == "error" }.map { it.code })
        assertEquals(initResult.versionHash, report.versionHash)
        assertEquals(checkJson, root.resolve("build/snark/$JSON_REPORT").readText())

        val (built, buildJson, buildErrors) = snark("build", root.toString(), "--format", "html,jats", "--profile", profile, "--json")
        assertEquals(ExitCode.OK, built, buildErrors)
        val result = Json.decodeFromString(BuildResult.serializer(), buildJson)
        assertEquals(1, result.schemaVersion)
        assertEquals(listOf("article.xml", "html/index.html"), result.manifest.outputs.map { it.path }.filter { "/" !in it || it.endsWith("index.html") })
        assertTrue("Built " in buildErrors, buildErrors)

        // the commands write their calls to the event log of the package, numbered across commands
        val events = FileEventLog.read(root.resolve(FileEventLog.DEFAULT_PATH))
        assertEquals(listOf(1L to "package.check", 2L to "package.build"), events.map { it.seq to it.operation })
        assertTrue(events.all { it.actorKind == "human" && it.outcome == "ok" && it.target.endsWith("@${initResult.versionHash}") })
    }

    @Test
    fun agentValidateAcceptsTheExamplesAndRejectsAManifestWithoutAResponsiblePerson(@TempDir directory: Path) {
        val example = Path("../examples/agents/reproducibility-reviewer/agent.yaml")
        val (valid, summary, reserved) = run("agent", "validate", example.toString())
        assertEquals(ExitCode.OK, valid)
        assertTrue("valid agent 'reproducibility-reviewer'" in summary, summary)
        assertEquals(2, Regex("""^info agent\.scope\.reserved""", RegexOption.MULTILINE).findAll(reserved).count(), reserved)

        val broken = directory.resolve("agent.yaml")
        broken.writeText(example.readText().replace(Regex("""\n  responsible: .*"""), ""))
        val (invalid, _, errors) = run("agent", "validate", broken.toString())
        assertEquals(ExitCode.ERRORS, invalid)
        assertTrue("error agent.field.missing" in errors && "vendor.responsible" in errors, errors)
    }

    @Test
    fun graphImpactAndBasisOfTheExampleArticle(@TempDir directory: Path) {
        val article = "../examples/document/data/article"
        val events = directory.resolve("events.jsonl").toString()
        // the manifest and nine Markdown fragments are the leaves; the two diagrams give the longest derivation
        val stats = Json.decodeFromString(GraphStats.serializer(), run("graph", article, "--stats", "--json", "--events", events).second)
        assertEquals(listOf(10, 2, 1, 0), listOf(stats.N, stats.d, stats.L, stats.cycles))
        assertEquals(2, stats.links["derived-from"])
        val (graphCode, dot) = run("graph", article, "--dot", "--events", events)
        assertEquals(ExitCode.OK, graphCode)
        assertTrue(dot.startsWith("digraph ") && "\"document\" -> \"layer/profile\" [label=\"layered-by\"];" in dot, dot)

        // an edit of a section fragment reaches the document; a diagram stands on the fragment with its source
        val (impactCode, impact) = run("impact", "fragment/model.intro", "--dir", article, "--events", events)
        assertEquals(ExitCode.OK, impactCode)
        assertTrue(impact.startsWith("document (document)  fragment/model.intro -> document\n"), impact)
        val basis = Json.decodeFromString(
            ObjectClosure.serializer(),
            run("basis", "diagram/da490a5dfe866ac9", "--evidence-only", "--dir", article, "--events", events, "--json").second,
        )
        assertEquals(listOf("fragment/model.impact", "diagram/da490a5dfe866ac9"), basis.nodes.map { it.node.key })

        assertEquals(ExitCode.USAGE, run("basis", "no-such-key", "--dir", article, "--events", events).first)

        // a version compared with itself has no changed node and no class
        val (compareCode, compare) = run("compare", article, article, "--events", events)
        assertEquals(ExitCode.OK, compareCode)
        assertTrue("Class: none: no node changed\nChanged nodes (0):\n" in compare, compare)
        // the report for the author is in the language of the article
        val report = run("compare", article, article, "--format", "md", "--events", events).second
        assertEquals("## Класс правки: нет\n\nНи один узел не изменился.\n", report)
    }

    @Test
    fun traceReportGivesTheMetricsOfATrace() {
        val trace = "../snark-agents/src/jvmTest/resources/traces/partial.jsonl"
        val (code, text) = run("agent", "trace-report", trace)
        assertEquals(ExitCode.OK, code)
        assertTrue("provenance coverage: 80% (4 of 5 claims anchored)" in text && "evidence closure: 20%" in text, text)
        val metrics = Json.decodeFromString(TraceMetrics.serializer(), run("agent", "trace-report", trace, "--json").second)
        assertEquals(0.2 to 90_000L, metrics.evidenceClosure to metrics.timeToResultMs)
    }

    @Test
    fun theContextHasThePluginsOfAPackageBuild() {
        val context = snarkContext(Path("build/snark-home"))
        listOf(SnarkHtml.tag, SnarkCite.tag, SnarkMath.tag, SnarkCheck.tag, SnarkAgents.tag).forEach { tag: PluginTag ->
            assertTrue(context.plugins.find(true) { it.tag == tag } != null, "plugin ${tag.name}")
        }
    }
}
