package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Assumptions.assumeTrue
import org.junit.jupiter.api.Tag
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.names.Name
import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.Severity
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import space.kscience.snark.pkg.renderOptions
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: acceptance tests of R0-07 (T8): broken packages (benchmarks of R0-11 T10) and the example article
class AcceptanceTest {

    // the benchmark packages, each with its known defects, and the journal they are written for
    private val benchmarks = Path("../benchmarks/packages")
    private val benchmarkProfile = JournalProfile.read(Path("../benchmarks/profile"))

    private val context = Context {
        plugin(SnarkHtml)
        plugin(SnarkCite)
        plugin(SnarkCheck)
    }

    /** Renders the package in [directory] in strict mode and runs every check of the context offline. */
    private fun check(directory: Path, profile: (space.kscience.snark.pkg.ResearchPackage) -> JournalProfile): CheckReport =
        runBlocking {
            val pkg = context.request(SnarkHtml).readPackage(directory)
            val journal = profile(pkg)
            val document = ExportPageContext(context, Name.EMPTY)
                .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(journal, strict = true))
            runChecks(CheckContext(pkg, journal, document, offline = true), context.packageChecks())
        }

    private fun CheckReport.offlineResults(): List<CheckResult> =
        results.filter { it.diagnostic.severity != Severity.NOT_RUN }

    @Test
    fun theCatalogHasEveryCheckOnce() {
        val ids = context.packageChecks().map { it.id }
        assertEquals(25, ids.size)
        assertEquals(builtInChecks.map { it.id }.sorted(), ids)
        // diagnostic.explain knows every check
        assertEquals(emptyList(), ids.filter { DiagnosticCatalog.explain(it) == null })
    }

    @Test
    fun brokenPackagesGiveExactlyTheExpectedCodes() {
        val packages = benchmarks.listDirectoryEntries().filter { it.isDirectory() }.sorted()
        assertEquals(12, packages.size)
        packages.forEach { directory ->
            val report = check(directory) { benchmarkProfile }
            val defects = BenchmarkDefect.read(directory)
            // the defects found offline are exactly the results; nothing else is reported (no false alarm, for the
            // paragraph addressed to agents either)
            val expected = defects.filter { it.detectable == BenchmarkDefect.OFFLINE }.map { "${it.check} ${it.code}" }.sorted()
            assertEquals(expected, report.offlineResults().map { "${it.check} ${it.diagnostic.code}" }.sorted(), directory.name)
            // a defect only the network finds is reported offline as not checked, never as passed
            defects.filter { it.detectable == BenchmarkDefect.NETWORK }.forEach { defect ->
                assertTrue(report.results.any { it.check == defect.check && it.diagnostic.severity == Severity.NOT_RUN }, directory.name)
            }
            // diagnostic.explain knows every code the checks report
            assertEquals(emptyList(), report.results.map { it.diagnostic.code }.filter { DiagnosticCatalog.explain(it) == null }, directory.name)
            // offline, every network check is reported as not run, never as passed
            assertEquals(networkChecks.size, report.results.count { it.diagnostic.severity == Severity.NOT_RUN }, directory.name)
            // every error and warning tells how to fix it
            assertTrue(report.results.filter { it.diagnostic.severity <= Severity.WARNING }.all { !it.diagnostic.hint.isNullOrBlank() }, directory.name)
            // a package with an error in the manifest or declarations or with an artifact problem never gets a level
            val broken = report.offlineResults().any {
                (it.group in setOf("manifest", "declarations") && it.diagnostic.severity == Severity.ERROR) || it.group == "artifacts"
            }
            if (broken) assertEquals("none", report.level, directory.name)
        }
    }

    @Test
    @Tag("external")
    fun theNetworkFindsTheSourceWhoseDoiLeadsToAnotherWork() = runBlocking {
        val directory = benchmarks.resolve("11-fabricated-source")
        val pkg = context.request(SnarkHtml).readPackage(directory)
        val document = ExportPageContext(context, Name.EMPTY)
            .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(benchmarkProfile, strict = true))
        val report = KtorCheckHttp().use { http ->
            runChecks(CheckContext(pkg, benchmarkProfile, document, offline = false, http), context.packageChecks())
        }
        // without an answer of Crossref the check can't run: the test is skipped, as without the network
        assumeTrue(report.results.none { it.check == "cite.doi.exists" && it.diagnostic.severity == Severity.NOT_RUN }, "Crossref is not reachable")
        val found = report.results.filter { it.diagnostic.severity != Severity.NOT_RUN }.map { "${it.check} ${it.diagnostic.code}" }
        BenchmarkDefect.read(directory).filter { it.detectable == BenchmarkDefect.NETWORK }.forEach { defect ->
            assertTrue("${defect.check} ${defect.code}" in found, "${defect.id}: $found")
        }
    }

    @Test
    fun theExampleArticleHasNoErrorsButItsKnownReferences() {
        val report = check(Path("../examples/document/data/article")) { it.findProfile(userProfiles = null).profile }
        val errors = report.offlineResults().filter { it.diagnostic.severity == Severity.ERROR }
        // the article holds Section 4 only: its references to the other sections are known to have no target
        assertEquals(List(5) { "ref.unknown" }, errors.map { it.diagnostic.code })
        assertEquals(setOf("structure.labels"), errors.map { it.check }.toSet())
    }
}
