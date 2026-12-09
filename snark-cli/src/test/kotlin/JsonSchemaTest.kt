package space.kscience.snark.cli

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import space.kscience.snark.agents.BuildResult
import space.kscience.snark.agents.ObjectClosure
import space.kscience.snark.agents.ObjectGraph
import space.kscience.snark.agents.TraceMetrics
import space.kscience.snark.agents.VersionComparison
import space.kscience.snark.agents.jsonSchema
import space.kscience.snark.check.CheckReportData
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

// LLM generated code: the stability test of the --json schemas (R0-11 T6)
class JsonSchemaTest {

    private val json = Json { prettyPrint = true; prettyPrintIndent = "  " }

    /** The schema of a document: the JSON Schema of its serializer with an identifier, a title and a description. */
    private fun schema(name: String, title: String, description: String, serializer: KSerializer<*>): String {
        val generated = serializer.descriptor.jsonSchema()
        val document = buildJsonObject {
            put("\$schema", JsonPrimitive("https://json-schema.org/draft/2020-12/schema"))
            put("\$id", JsonPrimitive("https://sciprog.center/snark/$name-1.schema.json"))
            put("title", JsonPrimitive(title))
            put("description", JsonPrimitive(description))
            generated.forEach { (key, value) -> put(key, value) }
        }
        return json.encodeToString(JsonObject.serializer(), document) + "\n"
    }

    /**
     * A change of a document class changes its schema, and this test fails until the file in `docs/schemas` is
     * updated (with `-Dsnark.updateSchemas=true`) and `schemaVersion` is raised if old readers would break.
     */
    @Test
    fun theSchemasOfTheJsonDocumentsAreTheCommittedOnes() {
        val directory = Path("../docs/schemas")
        val schemas = mapOf(
            "snark-init" to schema(
                "snark-init", "snark init --json", "The package created from the template of a journal profile.",
                InitResult.serializer(),
            ),
            "snark-check" to schema(
                "snark-check", "snark check --json",
                "The check report of a package, as check-report.json has it and the MCP tool check returns it.",
                CheckReportData.serializer(),
            ),
            "snark-build" to schema(
                "snark-build", "snark build --json",
                "The files built from a package, the build manifest and the diagnostics, as the MCP tool build returns them.",
                BuildResult.serializer(),
            ),
            "snark-trace-report" to schema(
                "snark-trace-report", "snark agent trace-report --json",
                "The metrics of a trace: provenance coverage, evidence closure, time to result and human actions.",
                TraceMetrics.serializer(),
            ),
            "object-graph" to schema(
                "object-graph", "snark graph --json", "The research object as a graph, as the MCP tool get_graph returns it.",
                ObjectGraph.serializer(),
            ),
            "version-compare" to schema(
                "version-compare", "snark compare --json",
                "Two versions of a package compared: the changed nodes, the class of the edit, the impact, evidence problems and changed rendered nodes, as the MCP tool compare_versions returns them.",
                VersionComparison.serializer(),
            ),
            "object-closure" to schema(
                "object-closure", "snark impact --json, snark basis --json",
                "The nodes an edit may change or a node stands on, with paths, as the MCP tools find_impact and find_basis return them.",
                ObjectClosure.serializer(),
            ),
        )
        val update = System.getProperty("snark.updateSchemas") == "true"
        schemas.forEach { (name, text) ->
            val file = directory.resolve("$name.schema.json")
            if (update) {
                directory.createDirectories()
                file.writeText(text)
            }
            assertEquals(text, if (file.exists()) file.readText() else "", "$file differs; see the KDoc of this test")
        }
    }
}
