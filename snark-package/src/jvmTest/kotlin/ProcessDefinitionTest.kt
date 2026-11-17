package space.kscience.snark.pkg

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals

// LLM generated code: tests of the process section of a profile (R0-11 T8)
class ProcessDefinitionTest {

    @Test
    fun theExampleProcessIsValidAndBrokenOnesAreReported() {
        assertEquals(emptyList(), ProcessDefinition.validate(JournalProfile.read(Path("../examples/profiles/snark-journal-se"))))

        val broken = JournalProfile.readYaml(
            """
            review:
              states: [submitted, decided, decided]
              transitions:
                - { from: submitted, to: archived, by: robot, effect: APPROVE }
              roles:
                reviewer: { fill: [human, crowd], min: { agent: 0 } }
              deadlines: { review: three weeks }
            """.trimIndent()
        )
        assertEquals(
            listOf(
                "the state 'decided' is listed twice.",
                "the role 'reviewer' is filled by 'crowd'.",
                "the role 'reviewer' requires a minimum of 'agent', which may not fill it.",
                "the minimum of 'agent' in the role 'reviewer' is not a positive number.",
                "transition 1 has the unknown state 'archived'.",
                "transition 1 is made by 'robot', which is not a role of the process.",
                "transition 1 has the effect 'APPROVE'.",
                "the deadline 'review' is 'three weeks', not an ISO-8601 duration.",
            ),
            ProcessDefinition.validate(broken).map { it.message.removePrefix("Process 'review': ") },
        )
    }

    @Test
    fun theSchemaHasTheValuesOfTheValidator() {
        val process = Json.parseToJsonElement(Path("../docs/schemas/process.schema.json").readText())
            .jsonObject["\$defs"]!!.jsonObject["process"]!!.jsonObject["properties"]!!.jsonObject
        val effect = process["transitions"]!!.jsonObject["items"]!!.jsonObject["properties"]!!.jsonObject["effect"]!!
        assertEquals(ProcessDefinition.EFFECTS, effect.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content })
        val fill = process["roles"]!!.jsonObject["additionalProperties"]!!.jsonObject["properties"]!!.jsonObject["fill"]!!
        assertEquals(ProcessDefinition.FILL, fill.jsonObject["items"]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content })
    }
}
