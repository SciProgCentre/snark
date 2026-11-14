package space.kscience.snark.html.document

import space.kscience.dataforge.context.Global
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.asName
import kotlin.test.Test
import kotlin.test.assertEquals

class FtlDocumentProcessorTest {

    private fun processor(meta: Meta = Meta.EMPTY) = FtlDocumentProcessor(
        Global,
        object : DocumentBuilder {
            override val route: Name = "doc".asName()
            override val documentMeta: Meta = meta
            override val data: DataTree<*> = DataTree.EMPTY
            override suspend fun fragment(fragment: Data<*>, overrideMeta: Meta?) = Unit
            override suspend fun fragment(fragment: DocumentFragment, overrideMeta: Meta?) = Unit
        }
    )

    private fun label(id: String, number: Int, classes: String = "snark-label") =
        """<a class="$classes" id="$id" href="#$id">$number</a>"""

    @Test
    fun labelsAreCountedPerCounter() {
        val text = processor().process(
            "\${label(\"figure\", \"fig-a\")} \${label(\"figure\")} \${label(\"figure\", \"fig-c\")} \${label(\"table\")}"
        )
        assertEquals(
            listOf(label("fig-a", 1), label("snark_counter_figure_2", 2), label("fig-c", 3), label("snark_counter_table_1", 1))
                .joinToString(" "),
            text
        )
    }

    @Test
    fun sectionLevelsAreCountedIndependently() {
        val text = processor().process(
            "\${section(1, \"a\")} \${section(2, \"b\")} \${section(2, \"c\")} \${section(1, \"d\")} \${section(2, \"e\")}"
        )
        val classes = "snark-section snark-label"
        assertEquals(
            listOf(label("a", 1, classes), label("b", 1, classes), label("c", 2, classes), label("d", 2, classes), label("e", 3, classes))
                .joinToString(" "),
            text
        )
    }

    @Test
    fun referencesAreResolvedAfterRender() {
        val processor = processor()
        val text = processor.process("\${ref(\"fig-b\")}|\${ref(\"missing\")}|\${label(\"figure\")}|\${label(\"figure\", \"fig-b\")}")
        val (forward, unknown) = processor.resolveReferences(text).split("|")
        // a forward reference gets the number assigned later
        assertEquals("""<a class="snark-ref" href="#fig-b">2</a>""", forward)
        // current behaviour for an unknown key, to be replaced by a diagnostic in R0-04
        assertEquals("""<a class="snark-ref" href="#missing">??</a>""", unknown)
    }

    @Test
    fun documentMetaIsAvailable() {
        val processor = processor(Meta {
            "key" put "value"
            "counter[figure]" put 5
        })
        assertEquals("value", processor.process("\${documentMeta.get('key')}"))
        // the start value of a counter is taken from the document meta
        assertEquals(label("fig-a", 5) + label("fig-b", 6), processor.process("\${label(\"figure\", \"fig-a\")}\${label(\"figure\", \"fig-b\")}"))
    }
}
