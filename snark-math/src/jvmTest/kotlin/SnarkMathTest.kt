package space.kscience.snark.math

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.gather
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.DocumentDescriptor
import space.kscience.snark.html.document.DocumentPass
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.RenderOptions
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.html.parseDirectory
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals

// LLM generated code: test of the SnarkMath plugin (R0-05 T6)
class SnarkMathTest {

    @Test
    fun thePluginAddsBothPassesToDocuments(@TempDir directory: Path) = runBlocking<Unit> {
        val source = "graph LR\n  a --> b"
        val root = directory.resolve("doc").createDirectories()
        root.resolve("document.yaml").writeText("fragments:\n  - { type: data, name: body }\n")
        root.resolve("body.md").writeText("```mermaid\n$source\n```\n")
        // a committed diagram file: mmdc is not needed, and the one given here does not exist
        val file = "${DiagramPass.DIRECTORY}/${DiagramRenderer.key(source)}.svg"
        root.resolve(file).apply { parent.createDirectories() }.writeText("<svg/>")

        val context = Context { plugin(SnarkHtml); plugin(SnarkMath, Meta { "mmdc" put "missing/mmdc" }) }
        val passes = context.gather<DocumentPass>(DocumentPass.DF_TYPE).values
        assertEquals(listOf(MathPass.ORDER, DiagramPass.ORDER), passes.map { it.order }.sorted())

        val data = context.request(SnarkHtml).parseDirectory(directory)
        val meta = Meta { DiagramPass.PACKAGE_ROOT_KEY put root.toString() }
        val document = ExportPageContext(context, "doc".asName()).renderDocument(
            data, "doc".asName(), DocumentDescriptor.read(data["doc.document"]!!.await() as Meta), RenderOptions(meta = meta),
        )

        assertContains(document.bodyHtml, "<img src=\"$file\"")
        assertEquals(emptyList(), document.diagnostics.map { it.code })
    }
}
