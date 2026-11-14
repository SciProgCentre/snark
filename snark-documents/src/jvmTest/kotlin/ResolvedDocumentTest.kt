package space.kscience.snark.html.document

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.AbstractPlugin
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.ContextBuilder
import space.kscience.dataforge.context.PluginFactory
import space.kscience.dataforge.context.PluginTag
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.Name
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
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

class ResolvedDocumentTest {

    /**
     * Writes a document of two fragments to [directory], renders it with [renderDocument] inside a probe page of
     * a static site and registers it with [document] as the page `site/doc.html`.
     */
    private fun render(
        directory: Path,
        options: RenderOptions = RenderOptions(),
        contextBuilder: ContextBuilder.() -> Unit = {},
    ): ResolvedDocument {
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

        val snark = Context {
            plugin(SnarkHtml)
            contextBuilder()
        }.request(SnarkHtml)
        val data = snark.parseDirectory(directory.resolve("data"))
        val name = "doc".asName()
        val descriptor = DocumentDescriptor.read(runBlocking { data["doc.document"]!!.await() } as Meta)

        lateinit var resolved: ResolvedDocument
        snark.staticSite(data, directory.resolve("site")) {
            // a document can be rendered without registering it as a page of its own
            page("probe") { resolved = runBlocking { renderDocument(name, descriptor, options) } }
            document(name, descriptor)
        }
        return resolved
    }

    @Test
    fun renderDocumentReturnsBodyLabelsReferencesAndAssets(@TempDir directory: Path) {
        val resolved = render(directory)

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
        assertContains(directory.resolve("site/doc.html").readText(), resolved.bodyHtml)
    }

    /** Replaces the word "Figure" and leaves a trace of the order in which passes run. */
    private class StubPass(override val order: Int, val replacement: String) : DocumentPass {
        override suspend fun apply(document: ResolvedDocument): ResolvedDocument = document.copy(
            bodyHtml = document.bodyHtml.replace("<p>Figure ", "<p>$replacement ") + "<!--$replacement-->",
            diagnostics = document.diagnostics + Diagnostic("stub.$order", Severity.INFO, "Stub pass.", null),
        )
    }

    /** Provides a pass through the context, as `snark-math` and `snark-cite` do. */
    private class StubPassPlugin : AbstractPlugin() {
        override val tag: PluginTag get() = Companion.tag

        override fun content(target: String): Map<Name, Any> = when (target) {
            DocumentPass.DF_TYPE -> mapOf("stub".asName() to StubPass(order = 20, replacement = "Fig."))
            else -> super.content(target)
        }

        companion object : PluginFactory<StubPassPlugin> {
            override val tag: PluginTag = PluginTag("test.stubPass")
            override fun build(context: Context, meta: Meta): StubPassPlugin = StubPassPlugin()
        }
    }

    @Test
    fun strictRenderRejectsAnUnknownReference(@TempDir directory: Path) {
        val resolved = render(directory, RenderOptions(strict = true))

        assertEquals(listOf("ref.unknown"), resolved.errors.map { it.code })
        // a build stops here; the message names the key and the fragment
        val failure = assertFailsWith<DocumentErrorsException> { resolved.requireNoErrors() }
        assertContains(failure.message!!, "'missing'")
        assertContains(failure.message!!, "doc.intro")
    }

    @Test
    fun passesFromContextAndOptionsAreAppliedInOrder(@TempDir directory: Path) {
        val resolved = render(directory, RenderOptions(passes = listOf(StubPass(order = 10, replacement = "Image")))) {
            plugin(StubPassPlugin)
        }

        // the pass of order 10 changes the element first, so the context pass of order 20 finds nothing to replace
        assertContains(resolved.bodyHtml, "<p>Image <a class=\"snark-label\" id=\"fig-a\"")
        assertContains(resolved.bodyHtml, "<!--Image--><!--Fig.-->")
        assertEquals(listOf("ref.unknown", "stub.10", "stub.20"), resolved.diagnostics.map { it.code })
        // the page made by document() gets the pass of the context
        assertContains(directory.resolve("site/doc.html").readText(), "<p>Fig. <a class=\"snark-label\" id=\"fig-a\"")
    }
}
