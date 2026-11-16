package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.LabelIndex
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the check runner and the JSON report (R0-07 T1)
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

    private fun context(root: Path): CheckContext {
        val packageRoot = root.resolve("package").createDirectories()
        packageRoot.resolve("document.yaml").writeText("id: demo-2026\nfragments:\n  - { type: data, name: body }\n")
        packageRoot.resolve("body.md").writeText("Text.\n")
        val profileRoot = root.resolve("profile").createDirectories()
        profileRoot.resolve("profile.yaml").writeText(
            """
            id: demo-journal
            version: 2
            checks:
              "demo.warn": { severity: error }
              "demo.off": { severity: off }
            """.trimIndent()
        )
        val pkg = Context { plugin(SnarkHtml) }.request(SnarkHtml).readPackage(packageRoot)
        val document = ResolvedDocument(
            DocumentDescriptor.empty(), Meta.EMPTY, "", LabelIndex(emptyMap()), emptyList(), emptyMap(), emptyList(),
        )
        return CheckContext(pkg, JournalProfile.read(profileRoot), document, offline = true)
    }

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
        assertTrue(CheckReport.TOOL.startsWith("snark-0."), CheckReport.TOOL)
    }
}
