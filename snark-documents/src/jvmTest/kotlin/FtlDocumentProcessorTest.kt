package space.kscience.snark.html.document

import space.kscience.dataforge.context.Global
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.asName
import kotlin.test.Test
import kotlin.test.assertContains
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
        processor.currentFragment = "doc.intro"
        val text = processor.process("\${ref(\"fig-b\")}|\${ref(\"missing\")}|\${label(\"figure\")}|\${label(\"figure\", \"fig-b\")}")
        val (forward, unknown) = processor.resolveReferences(text).split("|")
        // a forward reference gets the number assigned later
        assertEquals("""<a class="snark-ref" href="#fig-b">2</a>""", forward)
        // an unknown key keeps the placeholder and is reported with the fragment that uses it
        assertEquals("""<a class="snark-ref" href="#missing">??</a>""", unknown)
        val diagnostic = processor.diagnostics.single()
        assertEquals("ref.unknown", diagnostic.code)
        assertEquals(Severity.WARNING, diagnostic.severity)
        assertEquals(Location("doc.intro"), diagnostic.location)
        assertContains(diagnostic.message, "missing")
    }

    @Test
    fun labelsKeepCounterAndFragmentAndDuplicatesAreReported() {
        val processor = processor()
        processor.currentFragment = "doc.first"
        processor.process("\${label(\"figure\", \"fig-a\")} \${section(2, \"sec-a\")}")
        processor.currentFragment = "doc.second"
        val text = processor.process("\${label(\"figure\", \"fig-a\")} \${ref(\"fig-a\")} \${unknownFunction()}")

        assertEquals(
            listOf(Label("fig-a", "figure", "1", "doc.first"), Label("sec-a", "section[2]", "1", "doc.first")),
            processor.labels.values.toList()
        )
        // the number of the first definition is used
        assertContains(processor.resolveReferences(text), """<a class="snark-ref" href="#fig-a">1</a>""")
        // a duplicate key and a template error are reported with the fragment where they happen
        assertEquals(
            listOf("label.duplicate" to Severity.ERROR, "template.error" to Severity.ERROR),
            processor.diagnostics.map { it.code to it.severity }
        )
        assertEquals(setOf(Location("doc.second")), processor.diagnostics.map { it.location }.toSet())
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
