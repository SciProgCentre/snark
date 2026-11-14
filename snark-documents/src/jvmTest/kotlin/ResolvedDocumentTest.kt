package space.kscience.snark.html.document

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.page
import space.kscience.snark.html.parseDirectory
import space.kscience.snark.html.static.staticSite
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ResolvedDocumentTest {

    @Test
    fun renderDocumentReturnsBodyLabelsReferencesAndAssets(@TempDir directory: Path) {
        val documentDirectory = directory.resolve("data/doc").createDirectories()
        documentDirectory.resolve("document.yaml").writeText(
            """
            title: Test
            documentMeta:
              key: value
            fragments:
              - type: data
                name: intro
              - type: data
                name: body
            """.trimIndent()
        )
        documentDirectory.resolve("intro.md").writeText(
            "# \${section(1, \"sec-intro\")} Intro\n\nSee \${ref(\"fig-a\")} and \${ref(\"missing\")}."
        )
        documentDirectory.resolve("body.md").writeText("Figure \${label(\"figure\", \"fig-a\")}")
        documentDirectory.resolve("figures").createDirectories().resolve("a.png").writeBytes(byteArrayOf(1, 2, 3))

        val snark = Context { plugin(SnarkHtml) }.request(SnarkHtml)
        val data = snark.parseDirectory(directory.resolve("data"))
        val name = "doc".asName()
        val descriptor = DocumentDescriptor.read(runBlocking { data["doc.document"]!!.await() } as Meta)

        lateinit var resolved: ResolvedDocument
        val output = directory.resolve("site")
        snark.staticSite(data, output) {
            // a document can be rendered without registering it as a page of its own
            page("probe") { resolved = runBlocking { renderDocument(name, descriptor) } }
            document(name, descriptor)
        }

        assertEquals(listOf(Label("fig-a", "figure", "1", "doc.body")), resolved.labels.byCounter("figure"))
        assertEquals(Label("sec-intro", "section[1]", "1", "doc.intro"), resolved.labels["sec-intro"])
        assertEquals(
            listOf(ReferenceUse("fig-a", "doc.intro"), ReferenceUse("missing", "doc.intro")),
            resolved.references
        )
        assertEquals(listOf("ref.unknown"), resolved.diagnostics.map { it.code })
        assertEquals(setOf("figures/a.png"), resolved.assets.keys)
        assertEquals("value", resolved.meta["key"].string)

        // the body has resolved numbers and no page title; the document page contains exactly this body
        assertContains(resolved.bodyHtml, """<a class="snark-ref" href="#fig-a" data-snark-counter="figure">1</a>""")
        assertFalse("<h1 class=\"title\"" in resolved.bodyHtml)
        assertContains(output.resolve("doc.html").readText(), resolved.bodyHtml)
    }
}
