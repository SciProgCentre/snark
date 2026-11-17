package space.kscience.snark.agents

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path
import kotlin.io.path.readLines
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

// LLM generated code: tests of the event log v0 and event.append (R0-11 T8)
class EventLogTest {

    @Test
    fun aFileLogNumbersEventsAcrossThreadsAndInstances(@TempDir directory: Path) {
        val file = directory.resolve(".snark/events.jsonl")
        fun event(i: Int) = Event(type = Event.TOOL_CALL, time = "t$i", actor = "a", actorKind = "agent", target = "snark://j/p@h",
            operation = "package.info", durationMs = 1, outcome = Event.OK)

        // two logs on one file, as a command and a server of the same package
        val logs = listOf(FileEventLog(file), FileEventLog(file))
        val pool = Executors.newFixedThreadPool(8)
        val appends = (1..40).map { i -> pool.submit<Event> { logs[i % 2].append(event(i)) } }
        appends.forEach { it.get(30, TimeUnit.SECONDS) }
        pool.shutdown()

        val events = FileEventLog.read(file)
        assertEquals((1L..40L).toList(), events.map { it.seq }.sorted())
        assertEquals(events.map { it.seq }, events.map { it.seq }.sorted(), "lines are in the order of their numbers")
        assertEquals(41, FileEventLog(file).append(event(41)).seq)
        // absent values are not written: a line has the fields of its type
        assertTrue(file.readLines().first().let { "\"eventVersion\":0" in it && "\"text\"" !in it })
    }

    @Test
    fun anAgentAppendsClaimsAboutExistingNodesOnly(@TempDir root: Path) = runBlocking {
        root.resolve("document.yaml").writeText("id: event-test\nfragments:\n  - { type: data, name: body }\n")
        root.resolve("body.md").writeText("Text of the body.\n")
        val context = Context { plugin(SnarkHtml); plugin(SnarkAgents) }
        val pkg = context.request(SnarkHtml).readPackage(root)
        val log = FileEventLog(root.resolve(FileEventLog.DEFAULT_PATH))
        val session = OperationContext(pkg, JournalProfile.DEFAULT, Actor(ActorKind.AGENT, "agent", scopes = setOf("package.read")), log)
        val runner = context.request(SnarkAgents).runner()
        assertEquals(Effect.PROPOSE, runner.operations.getValue("event.append").effect)

        val node = session.researchObject(context).nodes.first().address
        suspend fun append(input: EventInput) = runner.run(runner.operations.getValue("event.append") as Operation<EventInput, EventAppended>, session, input)

        val first = append(EventInput("claim", text = "The body has one fragment.", anchors = listOf(node)))
        // a claim may rest on an earlier claim of the log
        val second = append(EventInput("claim", text = "The body is short.", anchors = listOf(node), evidence = listOf("event:1")))
        val output = append(EventInput("output", outputType = "summary", ref = "build/summary.md"))
        // a node of another version, an event that does not exist, a type an agent may not append
        val unknownNode = node.replace("@sha256:", "@sha256:0")
        listOf(
            EventInput("claim", text = "x", anchors = listOf(unknownNode)),
            EventInput("claim", text = "x", anchors = listOf(node), evidence = listOf("event:99")),
            EventInput("tool_call"),
        ).forEach { assertFailsWith<InvalidEventException> { append(it) } }

        // every call is a tool_call event of the same log, so the trace interleaves calls and claims
        val events = FileEventLog.read(log.file)
        assertEquals(
            listOf("claim", "tool_call", "claim", "tool_call", "output", "tool_call", "tool_call", "tool_call", "tool_call"),
            events.map { it.type },
        )
        assertEquals(listOf(1L, 3L, 5L), listOf(first.seq, second.seq, output.seq))
        assertEquals(listOf(Event.ERROR, Event.ERROR, Event.ERROR), events.takeLast(3).map { it.outcome })
        assertEquals("agent" to session.address(), events[0].actor to events[0].target)
    }

    @Test
    fun theSchemaHasTheFieldsAndValuesOfTheEvent() {
        val properties = Json.parseToJsonElement(Path("../docs/schemas/event.schema.json").readText())
            .jsonObject["properties"]!!.jsonObject
        val fields = Event.serializer().descriptor.let { d -> (0 until d.elementsCount).map(d::getElementName) }
        assertEquals(fields.sorted(), properties.keys.sorted())
        fun enum(key: String) = properties[key]!!.jsonObject["enum"]!!.jsonArray.map { it.jsonPrimitive.content }
        assertEquals(Event.TYPES, enum("type"))
        assertEquals(listOf(Event.OK, Event.DENIED, Event.ERROR), enum("outcome"))
        assertEquals(AgentManifest.OUTPUTS, enum("outputType"))
    }
}
