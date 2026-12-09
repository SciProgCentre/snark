package space.kscience.snark.agents

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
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

    /**
     * The reference edits of `resources/revisions` (R1-13 T5): each patch gets its class, or a new evidence problem
     * instead, and no node of a higher kind than the class changes in the rendered document, except by numbers.
     */
    @ParameterizedTest
    @CsvSource("surface,surface", "claim,claim", "processed,processed", "observation,observation", "against-evidence,")
    fun aReferenceEditGetsItsClass(patch: String, expected: String?, @TempDir directory: Path) = runBlocking<Unit> {
        val revisions = Path("src/jvmTest/resources/revisions")
        fun copy(from: Path, to: Path) = Files.walk(from).use { paths ->
            paths.filter { Files.isRegularFile(it) }.toList().forEach { file ->
                Files.copy(file, to.resolve(from.relativize(file).toString()).also { it.parent.createDirectories() }, StandardCopyOption.REPLACE_EXISTING)
            }
        }
        val old = directory.resolve("old").also { copy(revisions.resolve("base"), it) }
        val new = directory.resolve("new").also { copy(revisions.resolve("base"), it); copy(revisions.resolve("patches/$patch"), it) }

        val context = Context { plugin(SnarkHtml); plugin(SnarkAgents) }
        val pkg = context.request(SnarkHtml).readPackage(new)
        val session = OperationContext(pkg, pkg.findProfile(userProfiles = null).profile, Actor(ActorKind.AGENT, "agent", scopes = setOf("package.read")), MemoryEventLog())
        val result = context.request(SnarkAgents).runner().call(
            "version.compare", session, CompareInput(old.toString()), CompareInput.serializer(), VersionComparison.serializer(),
        )

        assertTrue(result.delta.isNotEmpty(), "Δ is empty")
        assertEquals(expected, result.revisionClass, result.delta.toString())
        assertEquals(emptyList(), result.violationsBefore)
        assertEquals(expected == null, result.newViolations.isNotEmpty(), result.newViolations.toString())
        if (expected != null) {
            // guaranteeBreaches: rendered changes of nodes above the class that are not only new numbers
            val rank = ResearchObject.KIND_RANKS.getValue(expected)
            assertEquals(emptyList(), result.rendered.filter { !it.numbersOnly && (ResearchObject.KIND_RANKS[it.kind] ?: -1) > rank })
        }
        // an edit of the wording leaves the data outside ↑Δ
        if (patch == "surface") assertTrue(result.impact.none { it.node.key == "artifact/1" })
    }
}
