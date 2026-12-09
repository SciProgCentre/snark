package space.kscience.snark.agents

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.names.Name
import space.kscience.snark.check.CheckContext
import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import space.kscience.snark.pkg.renderOptions
import java.nio.file.Path
import kotlin.io.path.writeText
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
                    (ResearchObject.DOCUMENT to 1) + (ResearchObject.DIAGRAM to 2) + (ResearchObject.LAYER to 2),
            graph.nodes.groupingBy { it.type }.eachCount()
        )
        // each diagram is derived from the fragment with its source, under the name of its file in figures/generated
        assertEquals(
            listOf(
                "diagram/8524db2f0f84288b" to "fragment/model.names", "diagram/da490a5dfe866ac9" to "fragment/model.impact",
            ).sortedBy { it.first },
            graph.byType(ResearchObject.DIAGRAM).map { node -> node.key to node.links.single { it.type == ResearchObject.DERIVED_FROM }.target }
                .sortedBy { it.first },
        )
        assertEquals(emptyList(), graph.diagnostics)
        // every node has a kind from the SNARK defaults: statements are claims, the rest is surface
        assertEquals(
            mapOf<String?, Int>("claim" to graph.byType(ResearchObject.STATEMENT).size, "surface" to graph.nodes.size - graph.byType(ResearchObject.STATEMENT).size),
            graph.nodes.groupingBy { it.kind }.eachCount(),
        )

        // ↑Δ of the fragment that defines a figure has the figure, the fragments that refer to it and the document;
        // ↓n of a diagram goes the other way: it stands on the fragment with its source, the document is not in it
        val plot = graph.byType("figure").first()
        val owner = "fragment/${plot.fragment}"
        val impact = graph.impact(listOf(owner)).nodes.associate { it.node.key to it.path }
        assertEquals(listOf(owner, plot.key), impact[plot.key])
        assertTrue(graph.referencesTo(plot.key).all { it.key in impact } && ResearchObject.DOCUMENT in impact)
        assertEquals(
            listOf(listOf("diagram/da490a5dfe866ac9", "fragment/model.impact"), listOf("diagram/da490a5dfe866ac9")),
            graph.basis("diagram/da490a5dfe866ac9", evidenceOnly = true).nodes.map { it.path },
        )
        assertEquals(listOf("diagram/da490a5dfe866ac9"), graph.impact(listOf("diagram/da490a5dfe866ac9")).nodes.map { it.node.key })
        // the document transcludes every fragment of the manifest, in its order, and is layered by the manifest,
        // then the profile
        val fragments = pkg.document.fragments.size
        assertEquals(
            graph.byType(ResearchObject.FRAGMENT).take(fragments).map { ObjectLink(ResearchObject.TRANSCLUDES, it.key) } +
                    listOf(ResearchObject.DESCRIPTOR_LAYER, ResearchObject.PROFILE_LAYER).map { ObjectLink(ResearchObject.LAYERED_BY, it) },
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

    @Test
    fun explicitDerivationLinksAreSeenInObjectGet(@TempDir root: Path) = runBlocking<Unit> {
        // a fragment derived from an artifact and from an unknown node, a figure derived from the artifact
        root.resolve("document.yaml").writeText(
            """
            id: derived-2026
            version: 1
            artifacts:
              - { kind: data, ref: "https://doi.org/10.5281/zenodo.1", license: CC-BY-4.0 }
              - { kind: code, ref: "https://example.org/repo", license: MIT }
            fragments:
              - { type: data, name: results }
            """.trimIndent()
        )
        root.resolve("results.md").writeText(
            """
            ---
            derivedFrom: [artifact/1, artifact/9]
            kind: claim
            ---
            <p>Definition ${'$'}{label("definition", "def-rate")}. A rate.</p>
            <figure data-derived-from="artifact/1 def-rate">
            <figcaption>Figure ${'$'}{label("figure", "fig-plot")}. A plot.</figcaption>
            </figure>
            """.trimIndent()
        )
        val context = Context { plugin(SnarkHtml); plugin(SnarkAgents) }
        val pkg = context.request(SnarkHtml).readPackage(root)
        val session = OperationContext(
            pkg, pkg.findProfile(userProfiles = null).profile,
            Actor(ActorKind.AGENT, "agent", scopes = setOf("package.read")), MemoryEventLog(),
        )
        suspend fun links(key: String) = Json.decodeFromJsonElement(
            ObjectContent.serializer(),
            context.request(SnarkAgents).runner().run("object.get", session, buildJsonObject { put("key", JsonPrimitive(key)) }),
        ).node.links.filter { it.type == ResearchObject.DERIVED_FROM }

        val derived = listOf(ObjectLink(ResearchObject.DERIVED_FROM, "artifact/1"))
        assertEquals(derived, links("fragment/results"))
        assertEquals(derived + ObjectLink(ResearchObject.DERIVED_FROM, "def-rate"), links("fig-plot"))
        // kinds: data is an observation, code is processed, the figure made from data is processed, the fragment
        // sets its own kind over the rule
        assertEquals(
            listOf("observation", "processed", "processed", "claim"),
            session.researchObject(context).let { graph -> listOf("artifact/1", "artifact/2", "fig-plot", "fragment/results").map { graph[it]?.kind } },
        )
        // the processed figure rests on a claim, the definition: against the direction of evidence
        assertEquals(
            listOf("The processed node 'fig-plot' is derived-from the claim node 'def-rate', of a lower rank."),
            KindAgainstEvidenceCheck.run(CheckContext(pkg, session.profile, session.document(context), offline = true), Meta.EMPTY)
                .map { it.message },
        )
        // the link to a node that does not exist is left out and reported
        assertEquals(
            listOf(ResearchObject.TARGET_UNKNOWN_CODE to "results"),
            session.researchObject(context).diagnostics.map { it.code to it.location?.fragment },
        )

        // under another profile only the profile layer changes; every address names the journal, so the journal
        // part of the addresses is left out of the comparison
        val other = OperationContext(
            pkg, JournalProfile.read(Path.of("../examples/profiles/mdpi-technologies")),
            Actor(ActorKind.AGENT, "agent", scopes = setOf("package.read")), MemoryEventLog(),
        )
        fun ResearchObject.withoutJournal() =
            nodes.associate { it.key to it.copy(address = it.address.replace(Regex("^snark://[^/]+/"), "")) }
        val before = session.researchObject(context).withoutJournal()
        val after = other.researchObject(context).withoutJournal()
        assertEquals(before.keys, after.keys)
        assertEquals(setOf(ResearchObject.PROFILE_LAYER), before.keys.filter { before[it] != after[it] }.toSet())
        assertTrue(before.getValue(ResearchObject.PROFILE_LAYER).hash!!.startsWith("sha256:"))
    }

    @Test
    fun aFigureDerivedFromItselfIsACycle(@TempDir root: Path) = runBlocking<Unit> {
        // the figure is made from the data fragment, which is made from the figure; the two fragments also refer to
        // each other, which is not a cycle
        root.resolve("document.yaml").writeText(
            """
            id: cycle-2026
            version: 1
            fragments:
              - { type: data, name: results }
              - { type: data, name: data }
            """.trimIndent()
        )
        root.resolve("results.md").writeText(
            """
            <figure data-derived-from="fragment/data">
            <figcaption>Figure ${'$'}{label("figure", "fig-plot")}. A plot of Table ${'$'}{ref("tab-raw")}.</figcaption>
            </figure>
            """.trimIndent()
        )
        root.resolve("data.md").writeText(
            """
            ---
            derivedFrom: [fig-plot]
            ---
            <table><caption>Table ${'$'}{label("table", "tab-raw")}. Values of Figure ${'$'}{ref("fig-plot")}.</caption></table>
            """.trimIndent()
        )
        val context = Context { plugin(SnarkHtml); plugin(SnarkCite); plugin(SnarkAgents) }
        val pkg = context.request(SnarkHtml).readPackage(root)
        val report = SnarkCommands.check(context, pkg, pkg.findProfile(userProfiles = null).profile)
        assertEquals(
            listOf("The node 'fragment/data' is derived from itself: fragment/data -> fig-plot -> fragment/data."),
            report.results.map { it.diagnostic }.filter { it.code == GraphCycleCheck.id }.map { it.message },
        )
    }
}
