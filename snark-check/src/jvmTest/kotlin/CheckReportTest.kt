package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import org.jsoup.Jsoup
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the check runner and the JSON and HTML reports (R0-07 T1, T7)
class CheckReportTest {

    private class StubCheck(
        override val id: String,
        override val group: String,
        override val network: Boolean = false,
        val diagnostics: () -> List<Diagnostic>,
    ) : PackageCheck {
        override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> = diagnostics()
    }

    private fun warning(fragment: String) =
        Diagnostic("demo.problem", Severity.WARNING, "A problem in $fragment.", Location(fragment), hint = "Fix it.")

    private val checks = listOf(
        // reported out of order; the profile makes the warnings errors
        StubCheck("demo.warn", "structure") { listOf(warning("b"), warning("a")) },
        StubCheck("demo.off", "structure") { listOf(warning("c")) },
        StubCheck("demo.net", "references", network = true) { error("must not run offline") },
        StubCheck("demo.boom", "manifest") { error("broken") },
        StubCheck("demo.info", "manifest") {
            listOf(Diagnostic("demo.note", Severity.INFO, "A note.", null))
        },
    )

    private fun context(root: Path): CheckContext = checkContext(
        root, "id: demo-2026",
        """
        id: demo-journal
        version: 2
        checks:
          "demo.warn": { severity: error }
          "demo.off": { severity: off }
        """.trimIndent(),
    )

    @Test
    fun theReportIsSortedAndDeterministic(@TempDir root: Path) = runBlocking<Unit> {
        val context = context(root)
        val report = runChecks(context, checks, tool = "snark-test")

        assertEquals(
            listOf(
                Triple("manifest", "check.failed", Severity.ERROR),
                Triple("manifest", "demo.note", Severity.INFO),
                Triple("references", "demo.net", Severity.NOT_RUN),
                Triple("structure", "demo.problem", Severity.ERROR),
                Triple("structure", "demo.problem", Severity.ERROR),
            ),
            report.results.map { Triple(it.group, it.diagnostic.code, it.diagnostic.severity) },
        )
        assertEquals(listOf("a", "b"), report.results.takeLast(2).map { it.diagnostic.location?.fragment })
        assertEquals(mapOf(Severity.ERROR to 3, Severity.WARNING to 0, Severity.INFO to 1, Severity.NOT_RUN to 1), report.summary)
        assertEquals("demo-journal@2", report.profile)

        // the same package and checks in another order give the same text
        val json = report.toJson()
        assertEquals(json, runChecks(context, checks.reversed(), tool = "snark-test").toJson())
        assertTrue("\"severity\": \"not_run\"" in json && "\"versionHash\": \"sha256:" in json, json)
        // the JSON form gives the report back, so a caller of the operation writes the same files
        assertEquals(json, report.toData().toReport().toJson())
        assertEquals(report.toHtml(), report.toData().toReport().toHtml())
        assertTrue(CheckReport.TOOL.startsWith("snark-0."), CheckReport.TOOL)
    }

    @Test
    fun theHtmlReportIsOnePageWithARowPerResult(@TempDir root: Path) = runBlocking<Unit> {
        // text from a package is shown as text, never as markup or a resource
        val markup = StubCheck("demo.markup", "references") {
            listOf(
                Diagnostic(
                    "demo.markup", Severity.WARNING, "Title <img src=\"https://evil.example/x.png\"> & <script>x()</script>",
                    Location("intro", 12), hint = "See <a href=\"https://example.org\">here</a>.",
                )
            )
        }
        val report = runChecks(context(root), checks + markup, tool = "snark-test")
        val html = report.toHtml()
        val page = Jsoup.parse(html)

        assertEquals(report.results.size, page.select("tr.result").size)
        assertTrue(page.select("script, link, img, iframe, object, [src], [href]").isEmpty(), html)
        assertEquals(1, page.select("style").size)
        assertTrue(page.text().contains("<script>x()</script>"))
        assertTrue("intro, line 12" in page.select("tr.warning td").map { it.text() })
        assertEquals(listOf("manifest", "references", "structure"), page.select("h2").map { it.text() })
        // the same report gives the same page
        assertEquals(html, runChecks(context(root), (checks + markup).reversed(), tool = "snark-test").toHtml())
    }
}
