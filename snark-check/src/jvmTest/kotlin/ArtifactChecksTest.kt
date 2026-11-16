package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Severity
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// LLM generated code: tests of the artifact and declaration checks and of the reproducibility level (R0-07 T4)
class ArtifactChecksTest {

    private val checks = manifestChecks + artifactChecks

    @Test
    fun aPackageWithImmutableLicensedArtifactsReachesU1(@TempDir root: Path) = runBlocking<Unit> {
        val manifest = """
            id: good-2026
            artifacts:
              - { kind: data, ref: "https://doi.org/10.5281/zenodo.1234567", license: CC-BY-4.0 }
              - { kind: code, ref: "swh:1:rev:309cf2674ee7a0749978cf8265ab91a60aea0f7d", license: MIT }
              - { kind: code, ref: "https://github.com/org/repo/tree/309cf2674ee7a0749978cf8265ab91a60aea0f7d", license: MIT }
            declarations:
              conflicts: none
              ai: { used: true, statement: "Code comments were drafted with an assistant.", tools: ["Assistant 1.0"] }
        """.trimIndent()
        // the declarations the journal requires come from the required paths of the profile
        val profile = "id: demo-journal\nversion: 1\nrequired: [declarations.conflicts]\n"
        val report = runChecks(checkContext(root, manifest, profile), checks)
        assertEquals(emptyList(), report.results)
        assertEquals("U1", report.level)
    }

    @Test
    fun brokenArtifactsAndDeclarationsAreReported(@TempDir root: Path) = runBlocking<Unit> {
        val manifest = """
            id: bad-2026
            artifacts:
              - { kind: code, ref: "https://github.com/org/repo/tree/main", description: scripts }
              - { kind: data, license: CC0-1.0 }
            declarations:
              conflicts: none
              ai: { used: true }
        """.trimIndent()
        val profile = """
            id: demo-journal
            version: 1
            checks:
              "declarations.present": { required: [conflicts, funding] }
        """.trimIndent()
        val report = runChecks(checkContext(root, manifest, profile), checks)
        assertEquals(
            listOf(
                "artifacts.immutable: The artifact 2 has no reference.",
                "artifacts.immutable: The reference 'https://github.com/org/repo/tree/main' of the artifact 1 (scripts) can change.",
                "artifacts.license: The artifact 1 (scripts) has no license.",
                "declarations.ai: The AI declaration says AI tools were used but has no statement.",
                "declarations.ai: The AI declaration says AI tools were used but names none.",
                "declarations.present: The manifest has no 'funding' declaration, which the journal requires.",
            ),
            report.results.map { "${it.check}: ${it.diagnostic.message}" }.sorted(),
        )
        assertEquals("none", report.level)
    }

    @Test
    fun theLevelIsNeverOverstated() {
        val all = setOf("manifest.required", "declarations.present", "artifacts.license", "artifacts.immutable")
        fun result(check: String, group: String, severity: Severity) =
            CheckResult(check, group, Diagnostic(check, severity, "Problem.", null, hint = "Fix it."))

        assertEquals("U1", reproducibilityLevel(emptyList(), all))
        assertEquals("U0", reproducibilityLevel(listOf(result("artifacts.immutable", "artifacts", Severity.ERROR)), all))
        // a manifest warning does not lower the level; an error does
        assertEquals("U1", reproducibilityLevel(listOf(result("manifest.authors.alias", "manifest", Severity.WARNING)), all))
        assertEquals("none", reproducibilityLevel(listOf(result("manifest.format", "manifest", Severity.ERROR)), all))
        // a license problem lowered to INFO by the profile still counts
        assertEquals("none", reproducibilityLevel(listOf(result("artifacts.license", "artifacts", Severity.INFO)), all))
        // a check that did not run proves nothing
        assertEquals("U0", reproducibilityLevel(emptyList(), all - "artifacts.immutable"))
        assertEquals("none", reproducibilityLevel(emptyList(), all - "artifacts.license"))
    }

    @Test
    fun immutableReferences() {
        listOf(
            "10.1000/xyz123", "doi:10.1000/xyz", "https://dx.doi.org/10.1000/xyz",
            "https://gitlab.com/g/p/-/blob/0123456789abcdef0123456789abcdef01234567/file.py",
            "https://example.org/archive?commit=0123456789abcdef0123456789abcdef01234567",
        ).forEach { assertTrue(ArtifactsImmutableCheck.isImmutable(it), it) }
        listOf(
            "https://github.com/org/repo", "https://github.com/org/repo/releases/tag/v1.0", "10.12/x",
            "https://github.com/org/repo/commit/0123456", "http://host/0123456789abcdef0123456789abcdef01234567",
        ).forEach { assertFalse(ArtifactsImmutableCheck.isImmutable(it), it) }
    }
}
