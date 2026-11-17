package space.kscience.snark.jats

import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.LabelIndex
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the JATS front matter (R0-09 T1)
class JatsFrontTest {

    private val document = ResolvedDocument(
        DocumentDescriptor.empty(), Meta.EMPTY, "<p>Text.</p>", LabelIndex(emptyMap()), emptyList(), emptyMap(), emptyList(),
    )

    /** Writes the JATS of a package with the [manifest] for a profile with the [profile] text into [root]. */
    private fun write(root: Path, manifest: String, profile: String, target: Path): List<Diagnostic> {
        val packageRoot = root.resolve("package").createDirectories()
        packageRoot.resolve("document.yaml").writeText(manifest + "\nfragments:\n  - { type: data, name: body }\n")
        packageRoot.resolve("body.md").writeText("Text.\n")
        val profileRoot = root.resolve("profile").createDirectories()
        profileRoot.resolve("profile.yaml").writeText(profile)
        val pkg = Context { plugin(SnarkHtml) }.request(SnarkHtml).readPackage(packageRoot)
        return writeJats(document, pkg, JournalProfile.read(profileRoot), target)
    }

    @Test
    fun theFrontComesFromTheManifestAndTheProfile(@TempDir root: Path) {
        val manifest = """
            id: jats-2026
            language: ru
            type: research-article
            license: CC-BY-4.0
            date: "2026-11-17"
            doi: "10.0000/jats.2026"
            title: { ru: "Ленивые деревья", en: "Lazy trees" }
            abstract: { ru: "Краткая аннотация.", en: "A short abstract." }
            plainSummary: { ru: "Просто о деревьях." }
            keywords: { ru: [деревья, метаданные], en: [trees, metadata] }
            contributors:
              - name: "Ivanov, Ivan"
                orcid: "0000-0002-1825-0097"
                email: ivanov@example.org
                corresponding: true
                roles: [conceptualization, writing-original-draft]
                affiliations: [{ name: SPC, ror: "https://ror.org/05qrfxd25" }]
              - name: Petrov P. P.
                roles: [software, reviewing]
                affiliations: [{ name: SPC, ror: "https://ror.org/05qrfxd25" }, { name: MIPT }]
        """.trimIndent()
        val profile = """
            id: jats-journal
            version: 1
            journal:
              title: { ru: "Журнал", en: "Journal" }
              issn: { electronic: "0000-0000" }
              publisher: { ru: "НЦФИ", en: "SPC" }
        """.trimIndent()
        val target = root.resolve("out/article.xml")
        assertEquals(emptyList(), write(root, manifest, profile, target))
        // a checkout with `core.autocrlf` may give the reference file CRLF line ends; the writer always writes `\n`
        val expected = javaClass.getResource("/front.xml")!!.readText().replace("\r\n", "\n")
        assertEquals(expected, target.readText())

        // the same package gives the same bytes
        val again = root.resolve("again.xml")
        write(root, manifest, profile, again)
        assertContentEquals(target.readBytes(), again.readBytes())
    }

    @Test
    fun whatIsMissingIsReported(@TempDir root: Path) {
        val target = root.resolve("article.xml")
        val diagnostics = write(root, "id: bare-2026\ndate: 17.11.2026", "id: bare-journal\nversion: 1\njournal: { issn: null }\n", target)
        val xml = target.readText()
        assertTrue("<pub-date-not-available/>" in xml && "<issn" !in xml, xml)
        // the schema requires an ISSN, so the article is not valid
        assertEquals(listOf("jats.issn.missing", "jats.metadata", JATS_SCHEMA_CODE), diagnostics.map { it.code })
        assertTrue("issn" in diagnostics.last().message, diagnostics.last().message)
        // a file that is not XML is one error
        val broken = root.resolve("broken.xml").apply { writeText("<article>") }
        assertEquals(listOf(Severity.ERROR), validateJats(broken).map { it.severity })
    }
}
