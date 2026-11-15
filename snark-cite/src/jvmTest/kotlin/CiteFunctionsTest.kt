package space.kscience.snark.cite

import space.kscience.dataforge.context.Context
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.document.DocumentBuilder
import space.kscience.snark.html.document.DocumentFragment
import space.kscience.snark.html.document.FtlDocumentProcessor
import kotlin.test.Test
import kotlin.test.assertEquals

class CiteFunctionsTest {

    @Test
    fun citeFunctionsWriteMarkersAndDoNotReplaceBuiltInFunctions() {
        // the functions reach the processor through the plugin of the context
        val processor = FtlDocumentProcessor(Context { plugin(SnarkCite) }, object : DocumentBuilder {
            override val route: Name = "doc".asName()
            override val documentMeta: Meta = Meta.EMPTY
            override val data: DataTree<*> = DataTree.EMPTY
            override suspend fun fragment(fragment: Data<*>, overrideMeta: Meta?) = Unit
            override suspend fun fragment(fragment: DocumentFragment, overrideMeta: Meta?) = Unit
        })

        assertEquals(
            listOf(
                """<span class="snark-cite" data-keys="peng2011" data-fragment="doc"></span>""",
                """<span class="snark-cite" data-keys="peng2011 baker2016" data-fragment="doc"></span>""",
                """<span class="snark-cite" data-keys="peng2011" data-locator="с. 12, &quot;a&quot;" data-fragment="doc"></span>""",
                """<section class="snark-bibliography" data-fragment="doc"></section>""",
            ).joinToString("|"),
            processor.process(
                "\${cite(\"peng2011\")}|\${cite(\"peng2011\", \"baker2016\")}|" +
                        "\${citeAt(\"peng2011\", \"с. 12, \\\"a\\\"\")}|\${bibliography()}"
            )
        )
        assertEquals(emptyList(), processor.diagnostics)
    }
}
