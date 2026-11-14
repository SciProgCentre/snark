package space.kscience.snark.pkg

import space.kscience.dataforge.context.Global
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
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JournalProfileTest {

    @Test
    fun defaultProfileDescribesTheEngineWithoutAJournal() {
        val profile = JournalProfile.DEFAULT

        assertEquals("snark-default", profile.id)
        assertEquals(1, profile.version)
        assertNull(profile.root)
        assertNull(profile.resource("theme/article.css"))
        assertTrue(profile.requiredPaths.isEmpty())
        assertEquals(Meta.EMPTY, profile.checkConfig("cite.doi.exists"))

        // any counter is counted from 1 and shown as the number alone, without a prefix
        val processor = FtlDocumentProcessor(Global, object : DocumentBuilder {
            override val route: Name = "doc".asName()
            override val documentMeta: Meta = Meta.EMPTY
            override val data: DataTree<*> = DataTree.EMPTY
            override suspend fun fragment(fragment: Data<*>, overrideMeta: Meta?) = Unit
            override suspend fun fragment(fragment: DocumentFragment, overrideMeta: Meta?) = Unit
        })
        listOf("figure", "definition", "anything").forEach { counter ->
            val rule = profile.counter(counter)
            assertNull(rule.prefix)
            // the first number the engine gives is the number the default rule describes
            processor.process("\${label(\"$counter\", \"key-$counter\")}")
            assertEquals(processor.labels.getValue("key-$counter").number, rule.format(rule.start))
        }
    }
}
