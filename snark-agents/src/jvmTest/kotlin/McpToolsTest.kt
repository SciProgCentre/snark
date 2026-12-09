package space.kscience.snark.agents

import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.shared.RequestOptions
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.Progress
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class McpToolsTest {

    @Test
    fun readToolsOfTheCatalogAnswerAnMcpClient() = runBlocking {
        val context = Context {
            plugin(SnarkHtml)
            plugin(SnarkCite)
            plugin(SnarkAgents)
        }
        val pkg = context.request(SnarkHtml).readPackage(Path.of("../examples/document/data/article"))
        val profile = pkg.findProfile(userProfiles = null).profile
        val events = MemoryEventLog()
        var scopes = setOf("package.read")
        val runner = context.request(SnarkAgents).runner()
        val session = OperationContext(pkg, profile, Actor(ActorKind.AGENT, "client"), events)
        // one rendered document for the session; the rights of the actor are those of the current call
        val server = runner.mcpServer { session.withActor(Actor(ActorKind.AGENT, "client", scopes = scopes)) }

        // the SDK client and the server talk through in-memory pipes, as over stdio
        val clientOut = PipedOutputStream()
        val serverOut = PipedOutputStream()
        server.createSession(
            StdioServerTransport(PipedInputStream(clientOut, 1 shl 20).asSource().buffered(), serverOut.asSink().buffered())
        )
        val client = Client(Implementation(name = "test", version = "0"))
        client.connect(
            StdioClientTransport(PipedInputStream(serverOut, 1 shl 20).asSource().buffered(), clientOut.asSink().buffered())
        )
        suspend fun tool(name: String, vararg arguments: Pair<String, Any?>): CallToolResult =
            client.callTool(name, mapOf(*arguments))

        // the tools are the operations of the catalog, with schemas derived from the serializers
        val tools = client.listTools().tools
        assertEquals(
            listOf(
                "build", "check", "compare_versions", "event_append", "explain_diagnostic", "find_basis", "find_impact", "find_references",
                "get_bibliography", "get_graph", "get_object", "list_objects", "package_info", "profile_requirements",
            ),
            tools.map { it.name }.sorted()
        )
        val getObject = tools.first { it.name == "get_object" }
        assertEquals(setOf("key", "format"), getObject.inputSchema.properties!!.keys)
        assertEquals(listOf("key"), getObject.inputSchema.required)
        assertContains(getObject.outputSchema!!.properties!!.keys, "content")

        fun CallToolResult.structured(): JsonObject = structuredContent!!
        fun CallToolResult.objects() = structured()["objects"]!!.jsonArray.map { it.jsonObject }

        val info = tool("package_info").structured()
        assertEquals(pkg.versionHash, info["versionHash"]!!.jsonPrimitive.content)
        assertEquals("snark-journal-se", info["profile"]!!.jsonPrimitive.content)
        assertEquals(pkg.document.fragments.size, info["fragments"]!!.jsonArray.size)

        // a figure is found in the list, read by its key and traced back to the fragments that refer to it
        val figures = tool("list_objects", "type" to "figure").objects()
        assertEquals(3, figures.size)
        val key = figures.first()["key"]!!.jsonPrimitive.content
        val figure = tool("get_object", "key" to key, "format" to "html").structured()
        assertContains(figure["content"]!!.jsonObject["content"]!!.jsonPrimitive.content, "id=\"$key\"")
        assertEquals(key, figure["node"]!!.jsonObject["key"]!!.jsonPrimitive.content)
        val users = tool("find_references", "key" to key).objects()
        assertTrue(users.isNotEmpty() && users.all { it["type"]!!.jsonPrimitive.content == "fragment" })
        // an edit of a fragment that refers to the figure reaches the document; the graph has every node
        val impact = tool("find_impact", "keys" to listOf(users.first()["key"]!!.jsonPrimitive.content)).structured()
        assertContains(impact["nodes"]!!.jsonArray.map { it.jsonObject["node"]!!.jsonObject["key"]!!.jsonPrimitive.content }, "document")
        assertContains(tool("get_graph").structured()["nodes"]!!.jsonArray.map { it.jsonObject["key"]!!.jsonPrimitive.content }, key)
        // a fragment is read as its Markdown source
        val fragment = tool("get_object", "key" to users.first()["key"]!!.jsonPrimitive.content).structured()
        assertEquals("source", fragment["format"]!!.jsonPrimitive.content)
        assertContains(fragment["content"]!!.jsonObject["content"]!!.jsonPrimitive.content, "ref(\"$key\")")

        assertEquals(12, tool("get_bibliography").structured()["entries"]!!.jsonArray.size)
        val requirements = tool("profile_requirements").structured()
        assertContains(requirements["required"]!!.jsonArray.map { it.jsonPrimitive.content }, "title.en")
        assertEquals(
            "Figure",
            requirements["counters"]!!.jsonObject["figure"]!!.jsonObject["prefix"]!!.jsonObject["en"]!!.jsonPrimitive.content
        )

        // the check runs offline on one group and reports its progress: the rendering, then each check
        scopes = setOf("package.read", CHECK_SCOPE)
        val progress = mutableListOf<Progress>()
        val report = client.callTool(
            "check", mapOf("offline" to true, "groups" to listOf("structure")),
            options = RequestOptions(onProgress = { synchronized(progress) { progress += it } }),
        ).structured()
        val results = report["results"]!!.jsonArray.map { it.jsonObject }
        assertTrue(results.all { it["group"]!!.jsonPrimitive.content == "structure" })
        // the five references to the chapters that are not in the example
        assertEquals(5, results.count { it["code"]!!.jsonPrimitive.content == "ref.unknown" })
        assertEquals("not_run", results.first { it["check"]!!.jsonPrimitive.content == "structure.links.external" }["severity"]!!.jsonPrimitive.content)
        assertEquals(pkg.versionHash, report["versionHash"]!!.jsonPrimitive.content)
        val steps = synchronized(progress) { progress.toList() }
        assertTrue(steps.size >= 2 && steps.zipWithNext().all { (a, b) -> a.progress <= b.progress }, steps.toString())
        assertEquals(steps.last().total, steps.last().progress)
        val explanation = tool("explain_diagnostic", "code" to "ref.unknown").structured()
        assertEquals("structure.labels", explanation["check"]!!.jsonPrimitive.content)
        assertEquals(true, tool("explain_diagnostic", "code" to "no.such.code").isError)

        // a failure is an error result with the message: an unknown key, then a call without the right
        val unknown = tool("get_object", "key" to "fig-missing")
        assertEquals(true, unknown.isError)
        scopes = emptySet()
        val denied = tool("package_info")
        assertEquals(true, denied.isError)
        assertContains((denied.content.first() as TextContent).text, "`package.read`")

        // every call is in the event log
        assertEquals(14, events.events.size)
        assertEquals(listOf(Event.ERROR, Event.DENIED), events.events.takeLast(2).map { it.outcome })
        client.close()
        server.close()
    }
}
