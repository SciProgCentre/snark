package space.kscience.snark.jats

import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.Label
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

// LLM generated code: tests of the JATS writer (R0-09 T1-T3)
class JatsWriterTest {

    private fun document(body: String, labels: List<Label> = emptyList()) = ResolvedDocument(
        DocumentDescriptor.empty(), Meta.EMPTY, body, LabelIndex(labels.associateBy { it.key }), emptyList(), emptyMap(), emptyList(),
    )

    /** A reference file of the tests; a checkout with `core.autocrlf` may give it CRLF, the writer writes `\n`. */
    private fun reference(name: String) = javaClass.getResource("/$name")!!.readText().replace("\r\n", "\n")

    /**
     * Writes the JATS of the [document] of a package with the [manifest] for a profile with the [profile] text into
     * [root].
     */
    private fun write(
        root: Path, manifest: String, profile: String, target: Path, document: ResolvedDocument = document(""),
    ): List<Diagnostic> {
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
        assertEquals(reference("front.xml"), target.readText())

        // the same package gives the same bytes
        val again = root.resolve("again.xml")
        write(root, manifest, profile, again)
        assertContentEquals(target.readBytes(), again.readBytes())
    }

    @Test
    fun blocksOfTheBodyAreSectionsParagraphsListsAndQuotes(@TempDir root: Path) {
        val body = """
            <!-- a comment --><div hidden><h5>Page header</h5></div><script>run()</script>
            <p>Before   the first
              heading.</p>
            <h2><a class="snark-section snark-label" id="sec-model" href="#sec-model">1</a> The <em>model</em></h2>
            <p>Text with <em>em</em>, <strong>strong</strong>, <code>code</code>, x<sub>i</sub><sup>2</sup>,
              <span>a span</span>, a <a href="https://example.org/">link</a>,<br>a line break and <a href="#sec-names">a reference</a>.</p>
            <div class="note">Loose text <em>in a div</em><p>and a paragraph.</p></div>
            <h3><a class="snark-section snark-label" id="sec-names" href="#sec-names">1</a> Names</h3>
            <ul><li>Item</li><li><p>First</p><ol><li>nested</li></ol></li></ul>
            <blockquote>Quoted <p>text.</p></blockquote>
            <h5>Deep</h5>
            <aside>Unknown block.</aside>
            <h2>Without a label</h2>
            <p>Last.</p>
        """.trimIndent()
        val labels = listOf(Label("sec-model", "section[1]", "1", "intro"), Label("sec-names", "section[2]", "1.1", "names"))
        val target = root.resolve("article.xml")
        val diagnostics = write(
            root, "id: body-2026\nlanguage: en\ntitle: Body", "id: body-journal\nversion: 1\njournal: { issn: \"0000-0000\" }\n",
            target, document(body, labels),
        )
        assertEquals(reference("body.xml"), target.readText())
        // the internal link (a reference, mapped in T4) and the unknown block are reported with their fragments
        assertEquals(
            listOf("a" to "intro", "aside" to "names"),
            diagnostics.map { it.message.substringAfter('<').substringBefore('>') to it.location?.fragment },
        )
        assertEquals(setOf(JATS_UNMAPPED_CODE), diagnostics.map { it.code }.toSet())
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
