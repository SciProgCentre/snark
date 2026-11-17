package space.kscience.snark.jats

import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.html.SnarkHtml
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import space.kscience.snark.html.document.BibliographyEntry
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

// LLM generated code: tests of the JATS writer (R0-09 T1-T7)
class JatsWriterTest {

    private fun document(body: String, labels: List<Label> = emptyList(), bibliography: List<BibliographyEntry> = emptyList()) = ResolvedDocument(
        DocumentDescriptor.empty(), Meta.EMPTY, body, LabelIndex(labels.associateBy { it.key }), emptyList(), emptyMap(), emptyList(), bibliography,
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
            plainSummary: { ru: "Просто о деревьях.", en: "Trees, simply." }
            keywords: { ru: [деревья, метаданные], en: [trees, metadata] }
            contributors:
              - name: { ru: "Иванов, Иван", en: "Ivanov, Ivan" }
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
    fun labelledObjectsAndReferences(@TempDir root: Path) {
        fun label(key: String) = """<a class="snark-label" id="$key" href="#$key">1</a>"""
        fun ref(key: String, text: String = "1") = """<a class="snark-ref" href="#$key">$text</a>"""
        val body = """
            <h2><a class="snark-section snark-label" id="sec-a" href="#sec-a">1</a> Objects</h2>
            <p>See ${ref("fig-a")}, ${ref("tab-a")}, ${ref("lst-a")}, ${ref("def-a")}, ${ref("prop-a")}, ${ref("sec-a")}, ${ref("missing", "??")} and <span class="snark-cite"><a class="snark-cite-ref" href="#ref-knuth1984">[1]</a></span>.</p>
            <figure class="figure"><div class="figure-interactive"><figure class="snark-diagram"><img src="figures/generated/a.svg" alt="Diagram"><details class="snark-diagram-source"><summary>Source</summary><pre><code>graph TD</code></pre></details></figure></div><div class="figure-static"><img src="figures/tree.png" alt="A tree"></div><figcaption><p><strong>Figure ${label("fig-a")}.</strong> A <em>tree</em>.</p></figcaption></figure>
            <figure class="table"><figcaption><p><strong>Table ${label("tab-a")}.</strong> Classes.</p></figcaption><table><thead><tr><th><strong>Class</strong></th><th>Example</th></tr></thead><tbody><tr><td colspan="2"><p>one</p></td></tr></tbody></table><div class="table-footer">A note.</div></figure>
            <table><tr><td>plain</td></tr></table>
            <figure><figcaption><p><strong>Listing ${label("lst-a")}.</strong> Hello.</p></figcaption><pre><code class="language-kotlin">fun main() {
                println("&lt;hi&gt;")
            }
            </code></pre></figure>
            <div class="theorem def"><p><strong>Definition ${label("def-a")}</strong> (Tree). A tree is a set.</p><p>More text.</p><div class="math math-block">t = 1</div></div>
            <p><strong>Proposition ${label("prop-a")}.</strong> Trees grow.</p>
        """.trimIndent()
        val labels = listOf(
            Label("sec-a", "section[1]", "1", "intro"), Label("fig-a", "figure", "1", "intro"),
            Label("tab-a", "table", "1", "intro"), Label("lst-a", "listing", "1", "intro"),
            Label("def-a", "definition", "1", "intro"), Label("prop-a", "proposition", "1", "intro"),
        )
        val target = root.resolve("article.xml")
        val diagnostics = write(
            root, "id: body-2026\nlanguage: en\ntitle: Body", "id: body-journal\nversion: 1\njournal: { issn: \"0000-0000\" }\n",
            target, document(body, labels),
        )
        assertEquals(reference("objects.xml"), target.readText())
        // a reference to an unknown label and one to a source of a document without a reference list are text
        assertEquals(
            listOf("missing", "ref-knuth1984"),
            diagnostics.map { assertEquals(JATS_XREF_CODE, it.code); it.message.substringAfter('\'').substringBefore('\'') },
        )
    }

    @Test
    fun formulasAreMathml(@TempDir root: Path) {
        val math = """<math xmlns="http://www.w3.org/1998/Math/MathML" display="inline">"""
        val body = """
            <p>Inline <span class="math math-inline">$math<semantics>
              <mrow><msup><mi>a</mi><mn>2</mn></msup><mo>&lt;</mo><mtext> and </mtext></mrow>
              <annotation encoding="application/x-tex">a^2 &lt; \text{ and }</annotation></semantics></math></span>, broken <span class="math math-inline"><code class="math-error" title="unexpected">\bad</code></span> and ${"""<a class="snark-ref" href="#eq-a">(1)</a>"""}.</p>
            <div class="math math-block snark-equation" id="eq-a">${math.replace("inline", "block")}<semantics><mi>x</mi><annotation encoding="application/x-tex">x</annotation></semantics></math><span class="snark-equation-number"><a class="snark-label" href="#eq-a" data-snark-number="1">(1)</a></span></div>
            <div class="math math-block">y = 1</div>
        """.trimIndent()
        val target = root.resolve("article.xml")
        val diagnostics = write(
            root, "id: math-2026\nlanguage: en\ntitle: Math", "id: math-journal\nversion: 1\njournal: { issn: \"0000-0000\" }\n",
            target, document(body, listOf(Label("eq-a", "equation", "1", "intro"))),
        )
        assertEquals(emptyList(), diagnostics)
        assertEquals(reference("math.xml"), target.readText())
    }

    @Test
    fun backHasReferencesDeclarationsAndArtifacts(@TempDir root: Path) {
        val manifest = """
            id: back-2026
            language: en
            title: Back
            declarations:
              funding: "Grant 00-00-00000"
              conflicts: { en: "No conflict of interest.", ru: "Конфликта интересов нет." }
              dataAvailability: "The data are in the package."
              codeAvailability: "The code is in the repository."
              ai: { used: true, statement: "Drafts were checked by a language model.", tools: [Model 1.0] }
            artifacts:
              - { kind: code, ref: "https://example.org/repo/tree/0123456789abcdef0123456789abcdef01234567", license: MIT, description: Code }
              - { kind: data, ref: "doi:10.5281/zenodo.0000000" }
        """.trimIndent()
        fun item(json: String) = Json.parseToJsonElement(json).jsonObject
        val bibliography = listOf(
            BibliographyEntry(
                "knuth1984", 1, "Knuth D. E. <i>Literate Programming</i> // Comput. J. 1984. Vol. 27, no. 2. P. 97–111.",
                item("""{"id":"knuth1984","type":"article-journal","title":"Literate Programming","container-title":"The Computer Journal","author":[{"family":"Knuth","given":"Donald E."}],"issued":{"date-parts":[[1984]]},"volume":"27","issue":"2","page":"97-111","DOI":"10.1093/comjnl/27.2.97"}"""),
            ),
            BibliographyEntry(
                "sicp", 2, "Abelson H. Structure and Interpretation. MIT Press, 1996.",
                item("""{"id":"sicp","type":"book","title":"Structure and Interpretation","author":[{"family":"Abelson","given":"Harold"},{"literal":"MIT Team"}],"editor":[{"family":"Sussman"}],"issued":{"literal":"ca. 1996"},"publisher":"MIT Press","publisher-place":"Cambridge"}"""),
            ),
        )
        val body = """
            <p>See <span class="snark-cite"><a class="snark-cite-ref" href="#ref-knuth1984">[1]</a></span>.</p>
            <h2>References</h2>
            <div class="references"><section class="snark-bibliography"><ol><li id="ref-knuth1984"><span class="snark-bib-entry">Knuth…</span></li><li id="ref-sicp"><span class="snark-bib-entry">Abelson…</span></li></ol></section></div>
        """.trimIndent()
        val labels = listOf(Label("ref-knuth1984", "reference", "1", "refs"), Label("ref-sicp", "reference", "2", "refs"))
        val profile = "id: back-journal\nversion: 1\njournal: { issn: \"0000-0000\" }\n"
        val target = root.resolve("article.xml")
        assertEquals(emptyList(), write(root, manifest, profile, target, document(body, labels, bibliography)))
        assertEquals(reference("back.xml"), target.readText())

        // a reference list by hand has the text of its items only
        val manual = """<p>Text.</p><ol><li><a class="snark-label" id="ref-a" href="#ref-a">1</a> Author A. Title.</li></ol>"""
        val manualTarget = root.resolve("manual.xml")
        assertEquals(
            emptyList(),
            write(root, "id: manual-2026\ntitle: Manual", profile, manualTarget, document(manual, listOf(Label("ref-a", "reference", "1", "refs")))),
        )
        val xml = manualTarget.readText()
        assertTrue("<ref id=\"ref-a\">\n        <label>1</label>\n        <mixed-citation>Author A. Title.</mixed-citation>" in xml, xml)
        assertTrue("<list" !in xml, xml)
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
