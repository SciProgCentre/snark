package space.kscience.snark.agents

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import space.kscience.snark.html.document.Severity
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the agent manifest v0 (R0-11 T7)
class AgentManifestTest {

    @Test
    fun theExamplesAreValidAndBrokenManifestsAreNot(@TempDir directory: Path) {
        val examples = listOf("reference-checker", "reproducibility-reviewer", "review-board")
            .associateWith { AgentManifest.read(Path("../examples/agents/$it/agent.yaml")) }
        examples.forEach { (name, manifest) ->
            assertEquals(emptyList(), manifest.diagnostics.filter { it.severity <= Severity.WARNING }, name)
            assertEquals(name, manifest.id)
        }
        // rights the platform does not grant yet are accepted and reported as reserved
        assertEquals(
            listOf("review.comment.write", "sandbox.exec"),
            examples.getValue("reproducibility-reviewer").diagnostics
                .filter { it.code == AgentManifest.SCOPE_RESERVED_CODE }.map { it.message.substringAfter("'").substringBefore("'") },
        )
        assertEquals("team", examples.getValue("review-board").kind)

        // an unknown right, no responsible person, a team without members, an unknown field
        val text = Path("../examples/agents/reference-checker/agent.yaml").readText()
        val broken = directory.resolve("agent.yaml")
        broken.writeText(
            text.replace("  - package.check\n", "  - package.write\n")
                .replace("  responsible: \"Journal editor, editor@example.org\"\n", "")
                .replace("kind: agent", "kind: team") + "colour: red\n"
        )
        val manifest = AgentManifest.read(broken)
        assertTrue(!manifest.valid)
        assertEquals(
            listOf(
                AgentManifest.MISSING_CODE + " vendor.responsible", AgentManifest.SCOPE_UNKNOWN_CODE + " package.write",
                AgentManifest.MISSING_CODE + " members", AgentManifest.UNKNOWN_FIELD_CODE + " colour",
            ),
            manifest.diagnostics.map { d -> d.code + " " + Regex("""`([^`]+)`|'([^']+)'""").find(d.message)!!.groupValues.drop(1).first { it.isNotEmpty() } },
        )
        assertTrue(manifest.diagnostics.all { !it.hint.isNullOrBlank() && it.location?.fragment == "agent.yaml" })
    }

    @Test
    fun theSchemaHasTheValuesOfTheValidator() {
        val schema = Json.parseToJsonElement(Path("../docs/schemas/agent.schema.json").readText()).jsonObject
        val properties = schema["properties"]!!.jsonObject
        fun JsonObject.enum(vararg path: String): List<String> =
            path.fold(this) { item, key -> item[key]!!.jsonObject }["enum"]!!.jsonArray.map { it.jsonPrimitive.content }

        assertEquals(AgentManifest.FIELDS.sorted(), properties.keys.sorted())
        assertEquals(AgentManifest.SCHEMA, properties.enumOrConst("schema"))
        assertEquals(AgentManifest.KINDS, properties.enum("kind"))
        assertEquals(AgentManifest.ROLES, schema.enum("\$defs", "role"))
        assertEquals(AgentManifest.SCOPES, properties.enum("scopes", "items"))
        assertEquals(AgentManifest.NETWORKS, properties.enum("network"))
        assertEquals(AgentManifest.CONNECTIONS, properties.enum("connection", "properties", "type"))
        assertEquals(AgentManifest.MODEL_VIA, properties.enum("model", "properties", "via"))
        assertEquals(AgentManifest.OUTPUTS, properties.enum("output", "properties", "types", "items"))
        assertEquals(AgentManifest.WORKFLOW_STEPS, properties.enum("workflow", "items", "properties", "type"))
    }

    private fun JsonObject.enumOrConst(key: String): String = this[key]!!.jsonObject["const"]!!.jsonPrimitive.content
}
