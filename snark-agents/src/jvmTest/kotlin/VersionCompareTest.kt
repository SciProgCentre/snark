package space.kscience.snark.agents

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: the comparison of two versions of a package (R1-13 T3)
class VersionCompareTest {

    private fun writePackage(root: Path, definition: String) {
        root.resolve("data").createDirectories()
        root.resolve("data/values.csv").writeText("x,y\n1,2\n2,4\n")
        root.resolve("document.yaml").writeText(
            """
            id: compare-2026
            version: 1
            artifacts:
              - { kind: data, ref: data/values.csv, license: CC-BY-4.0 }
            fragments:
              - { type: data, name: results }
            """.trimIndent()
        )
        root.resolve("results.md").writeText(
            """
            <p>Definition ${'$'}{label("definition", "def-rate")}. $definition</p>
            <figure data-derived-from="artifact/1"><figcaption>Figure ${'$'}{label("figure", "fig-plot")}. Values of
            Definition ${'$'}{ref("def-rate")}.</figcaption></figure>
            """.trimIndent()
        )
    }

    @Test
    fun aReworkedDefinitionIsAClaimEdit(@TempDir directory: Path) = runBlocking<Unit> {
        val old = directory.resolve("old").also { writePackage(it, "A rate is a ratio.") }
        val new = directory.resolve("new").also { writePackage(it, "A rate is a ratio of two counts.") }

        val context = Context { plugin(SnarkHtml); plugin(SnarkAgents) }
        val pkg = context.request(SnarkHtml).readPackage(new)
        val events = MemoryEventLog()
        val session = OperationContext(pkg, pkg.findProfile(userProfiles = null).profile, Actor(ActorKind.AGENT, "agent", scopes = setOf("package.read")), events)
        val result = context.request(SnarkAgents).runner().call(
            "version.compare", session, CompareInput(old.toString()), CompareInput.serializer(), VersionComparison.serializer(),
        )

        // the fragment file and the definition changed; the data and the figure did not
        assertEquals(
            listOf(NodeChange("fragment/results", "fragment", "surface", "changed"), NodeChange("def-rate", "statement", "claim", "changed")),
            result.delta,
        )
        assertEquals("claim", result.revisionClass)
        assertTrue(result.impact.any { it.node.key == ResearchObject.DOCUMENT })
        assertEquals(emptyList(), result.newViolations)
        // the figure is rendered as before: a guarantee of the claim class holds for it
        assertTrue(result.rendered.none { it.key == "fig-plot" || it.key == "artifact/1" }, result.rendered.toString())

        // the report for the author states what the class guarantees, in the language of the package
        val report = result.toMarkdown()
        assertTrue(
            report.startsWith("## Revision class: claim\n\nObservations and processing did not change.\n") &&
                    "- `def-rate` (statement, claim): changed\n" in report && "### What the edit may change (4 nodes)\n" in report,
            report,
        )
        assertTrue("Наблюдения и обработка не изменились." in result.toMarkdown("ru"))

        // the event names both versions
        val event = events.events.single()
        assertEquals(result.new to listOf(result.old), event.target to event.related)
        assertTrue(result.old != result.new)

        // the result has the fields of its schema, and every required one
        val schema = Json.parseToJsonElement(Path("../docs/schemas/version-compare.schema.json").readText()).jsonObject
        val fields = (Json.encodeToJsonElement(VersionComparison.serializer(), result) as JsonObject).keys
        assertTrue(schema["properties"]!!.jsonObject.keys.containsAll(fields))
        assertTrue(fields.containsAll(schema["required"]!!.jsonArray.map { it.jsonPrimitive.content }))
    }
}
