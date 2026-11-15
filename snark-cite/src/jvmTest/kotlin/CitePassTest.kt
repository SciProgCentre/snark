package space.kscience.snark.cite

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.RenderOptions
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.html.parseDirectory
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CitePassTest {
    private val style = Path.of("../examples/profiles/snark-journal-se/csl/snark-numeric.csl")

    private val sources = """
        @article{peng2011, author = {Peng, Roger D.}, title = {Reproducible research}, journal = {Science},
          year = {2011}, doi = {10.1126/science.1213847}}
        @book{knuth2007, author = {Кнут, Дональд}, title = {Искусство программирования}, year = {2007}}
        @misc{unused2000, title = {Not cited}, year = {2000}}
    """.trimIndent()

    /** Renders a document with one Markdown fragment [body] and applies the pass. */
    private fun render(
        directory: Path,
        body: String,
        bibliography: String = sources,
        configured: Boolean = true,
    ): ResolvedDocument {
        val root = directory.resolve("doc").createDirectories()
        root.resolve("document.yaml").writeText("fragments:\n  - { type: data, name: body }\n")
        root.resolve("body.md").writeText(body)
        root.resolve("references.bib").writeText(bibliography)
        // what a package and its journal profile give: the bibliography file, the style and the language
        val meta = Meta {
            "bibliography" put "references.bib"
            "citation.style" put style.fileName.toString()
            "citation.locale" put "ru-RU"
            CitePass.PROFILE_ROOT_KEY put style.toAbsolutePath().parent.toString()
        }
        val context = Context {
            plugin(SnarkHtml)
            plugin(SnarkCite)
        }
        val data = context.request(SnarkHtml).parseDirectory(directory)
        return runBlocking {
            val descriptor = DocumentDescriptor.read(data["doc.document"]!!.await() as Meta)
            ExportPageContext(context, "doc".asName()).renderDocument(
                data, "doc".asName(), descriptor, RenderOptions(meta = if (configured) meta else Meta.EMPTY)
            )
        }
    }

    private fun ResolvedDocument.codes() = diagnostics.map { it.code to it.severity }

    @Test
    fun citationsAreNumberedAndTheListIsBuilt(@TempDir directory: Path) {
        val document = render(
            directory,
            "First \${cite(\"knuth2007\")}, then \${cite(\"peng2011\", \"knuth2007\")} and \${citeAt(\"peng2011\", \"с. 5\")}.\n\n" +
                    "\${bibliography()}\n\nAfter the list."
        )

        // citations link to the entries; numbers follow the first mention
        val citations = document.body.select("span.snark-cite")
        assertEquals(listOf("[1]", "[1, 2]", "[2, с. 5]"), citations.map { it.text() })
        assertEquals(listOf("cite-knuth2007-1", "cite-peng2011-1", "cite-peng2011-2"), citations.map { it.id() })
        assertEquals("#ref-knuth2007", citations.first()!!.selectFirst("a.snark-cite-ref")!!.attr("href"))
        assertFalse(document.bodyHtml.contains("data-fragment"))

        // the list stands at its marker, outside a paragraph, with the DOI link and the links back
        val section = document.body.selectFirst("section.snark-bibliography")!!
        assertEquals("body", section.parent()!!.normalName())
        assertEquals("After the list.", section.nextElementSibling()!!.text())
        val entries = section.select("ol > li")
        assertEquals(listOf("ref-knuth2007", "ref-peng2011"), entries.map { it.id() })
        assertEquals(listOf("1", "2"), entries.map { it.attr("data-snark-number") })
        assertEquals("Кнут Д. Искусство программирования. 2007.", entries[0].selectFirst(".snark-bib-entry")!!.text())
        assertEquals(
            "https://doi.org/10.1126/science.1213847", entries[1].selectFirst("a.snark-doi")!!.attr("href")
        )
        assertEquals(null, entries[0].selectFirst("a.snark-doi"))
        // the first source is cited at two places, the second one at two places too
        assertEquals(
            listOf("#cite-knuth2007-1", "#cite-peng2011-1"), entries[0].select(".snark-backrefs a").map { it.attr("href") }
        )

        // structured data and labels of the entries; the source that is not cited is only reported
        assertEquals(listOf("knuth2007" to 1, "peng2011" to 2), document.bibliography.map { it.key to it.number })
        assertContains(document.bibliography[1].item.toString(), "10.1126/science.1213847")
        val label = document.labels["ref-peng2011"]!!
        assertEquals("reference" to "2", label.counter to label.number)
        assertEquals("li", document.ownerOf(label)!!.normalName())
        assertEquals(listOf("cite.unused" to Severity.INFO), document.codes())
    }

    @Test
    fun problemsOfCitationsAreDiagnostics(@TempDir directory: Path) {
        // an unknown key names the fragment; without a marker the list goes to the end with a warning
        val unknown = render(directory.resolve("a"), "Text \${cite(\"missing2020\", \"peng2011\")} and \${cite(\"missing2020\")}.")
        assertEquals(
            listOf(
                "cite.key.unknown" to Severity.ERROR, "cite.key.unknown" to Severity.ERROR,
                "cite.bibliography.missing" to Severity.WARNING,
                "cite.unused" to Severity.INFO, "cite.unused" to Severity.INFO,
            ),
            unknown.codes()
        )
        assertEquals("doc.body", unknown.diagnostics.first().location?.fragment)
        assertContains(unknown.diagnostics.first().message, "missing2020")
        assertEquals(listOf("[1]", "[??]"), unknown.body.select("span.snark-cite").map { it.text() })
        assertTrue(unknown.body.children().last()!!.hasClass("snark-bibliography"))
        assertTrue(unknown.errors.isNotEmpty())

        // a hand-written list and citations in one document
        val mixed = render(directory.resolve("b"), "\${cite(\"peng2011\")}\n\n1. \${label(\"reference\", \"ref-a\")} A source.")
        assertEquals(listOf("cite.mixed" to Severity.ERROR), mixed.codes())

        // a broken bibliography file: the file and the line
        val broken = render(directory.resolve("c"), "\${cite(\"peng2011\")}", "@book{a,\n  year = ,\n}\n")
        assertEquals(listOf("cite.source.parse" to Severity.ERROR), broken.codes())
        assertEquals("references.bib" to 2, broken.diagnostics.single().location.let { it?.fragment to it?.line })

        // citations in a document that names no bibliography file
        val missing = render(directory.resolve("e"), "\${cite(\"peng2011\")}", configured = false)
        assertEquals(listOf("cite.source.missing" to Severity.ERROR), missing.codes())

        // a document without citations is not touched
        val plain = render(directory.resolve("d"), "Plain <b>text</b>.")
        assertEquals(emptyList(), plain.codes())
        assertTrue(plain.bibliography.isEmpty())
    }
}
