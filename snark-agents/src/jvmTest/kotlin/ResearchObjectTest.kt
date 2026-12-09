package space.kscience.snark.agents

import kotlinx.coroutines.runBlocking
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.names.Name
import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import space.kscience.snark.pkg.renderOptions
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ResearchObjectTest {

    @Test
    fun articleNodesMatchLabelsAndReferences() {
        val context = Context {
            plugin(SnarkHtml)
            plugin(SnarkCite)
        }
        val pkg = context.request(SnarkHtml).readPackage(Path.of("../examples/document/data/article"))
        val profile = pkg.findProfile(userProfiles = null).profile
        val document = runBlocking {
            ExportPageContext(context, Name.EMPTY)
                .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(profile))
        }
        val graph = ResearchObject.build(pkg, profile, document)
        val labels = document.labels

        // every label is a node of the type of its counter; the reference list gives the `reference` nodes; the
        // article declares conflicts of interest
        assertEquals(
            labels.labels.values.groupingBy { ResearchObject.typeOf(it.counter) }.eachCount() +
                    (ResearchObject.FRAGMENT to pkg.document.fragments.size) + (ResearchObject.DECLARATION to 1) +
                    (ResearchObject.DOCUMENT to 1),
            graph.nodes.groupingBy { it.type }.eachCount()
        )
        // the document transcludes every fragment of the manifest, in its order
        val fragments = pkg.document.fragments.size
        assertEquals(
            graph.byType(ResearchObject.FRAGMENT).take(fragments).map { ObjectLink(ResearchObject.TRANSCLUDES, it.key) },
            graph[ResearchObject.DOCUMENT]?.links,
        )
        assertEquals(labels.byCounter("figure").map { it.key }, graph.byType("figure").map { it.key })
        assertEquals(labels.byCounter("reference").size, graph.byType(ResearchObject.REFERENCE).size)
        // definitions, propositions and other counters without a type of their own are statements
        assertTrue(graph.byType(ResearchObject.STATEMENT).map { it.key }.containsAll(labels.byCounter("definition").map { it.key }))
        assertEquals(graph.nodes.size, graph.nodes.map { it.key }.toSet().size)

        // a node has the address of this version and belongs to its fragment
        val figure = graph.byType("figure").first()
        assertEquals("snark://snark-journal-se/snark-2026-0001@${pkg.versionHash}#${figure.key}", figure.address)
        assertEquals(listOf(ObjectLink(ResearchObject.PART_OF, ResearchObject.fragmentKey(figure.fragment!!))), figure.links)

        // every cross-reference with a target is a link of the fragment that uses it: `cites` for the reference
        // list, `refers-to` for the rest
        val resolved = document.references.filter { labels[it.key] != null }
        assertTrue(resolved.isNotEmpty() && resolved.size < document.references.size)
        resolved.forEach { use ->
            val type = if (labels[use.key]!!.counter == "reference") ResearchObject.CITES else ResearchObject.REFERS_TO
            assertTrue(
                ObjectLink(type, use.key) in graph[ResearchObject.fragmentKey(use.fragment)]!!.links,
                "No link for ${use.key} in ${use.fragment}"
            )
        }
        assertEquals(
            resolved.filter { it.key == figure.key }.map { ResearchObject.fragmentKey(it.fragment) }.distinct(),
            graph.referencesTo(figure.key).map { it.key }
        )
    }
}
