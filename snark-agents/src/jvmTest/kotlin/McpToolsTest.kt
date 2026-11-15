package space.kscience.snark.agents

import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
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

    /** A minimal MCP client over in-memory pipes: JSON-RPC messages, one per line. */
    private class PipeClient(private val toServer: PipedOutputStream, fromServer: PipedInputStream) {
        private val reader = fromServer.bufferedReader()
        private var nextId = 1

        fun notify(method: String) {
            toServer.write((buildJsonObject { put("jsonrpc", "2.0"); put("method", method) }.toString() + "\n").toByteArray())
            toServer.flush()
        }

        /** Sends a request and returns the `result` of its response. */
        suspend fun request(method: String, params: JsonObject = JsonObject(emptyMap())): JsonObject {
            val id = nextId++
            val message = buildJsonObject {
                put("jsonrpc", "2.0"); put("id", id); put("method", method); put("params", params)
            }
            toServer.write((message.toString() + "\n").toByteArray())
            toServer.flush()
            return withTimeout(30_000) {
                withContext(Dispatchers.IO) {
                    generateSequence { reader.readLine() }.map { Json.parseToJsonElement(it).jsonObject }
                        .first { it["id"]?.jsonPrimitive?.int == id }
                }
            }["result"]?.jsonObject ?: error("No result for $method")
        }

        suspend fun tool(name: String, arguments: JsonObject = JsonObject(emptyMap())): JsonObject =
            request("tools/call", buildJsonObject { put("name", name); put("arguments", arguments) })
    }

    @Test
    fun readToolsOfTheCatalogAnswerAnMcpClient() = runBlocking {
        val context = Context {
            plugin(SnarkHtml)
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

        val clientOut = PipedOutputStream()
        val serverOut = PipedOutputStream()
        val client = PipeClient(clientOut, PipedInputStream(serverOut, 1 shl 20))
        server.createSession(
            StdioServerTransport(PipedInputStream(clientOut, 1 shl 20).asSource().buffered(), serverOut.asSink().buffered())
        )
        client.request("initialize", buildJsonObject {
            put("protocolVersion", "2025-06-18")
            putJsonObject("capabilities") {}
            putJsonObject("clientInfo") { put("name", "test"); put("version", "0") }
        })
        client.notify("notifications/initialized")

        // the tools are the operations of the catalog, with schemas derived from the serializers
        val tools = client.request("tools/list")["tools"]!!.jsonArray.map { it.jsonObject }
        assertEquals(
            listOf("find_references", "get_bibliography", "get_object", "list_objects", "package_info", "profile_requirements"),
            tools.map { it["name"]!!.jsonPrimitive.content }.sorted()
        )
        val getObject = tools.first { it["name"]!!.jsonPrimitive.content == "get_object" }
        assertEquals(setOf("key", "format"), getObject["inputSchema"]!!.jsonObject["properties"]!!.jsonObject.keys)
        assertEquals("key", getObject["inputSchema"]!!.jsonObject["required"]!!.jsonArray.single().jsonPrimitive.content)
        assertContains(getObject["outputSchema"]!!.jsonObject["properties"]!!.jsonObject.keys, "content")

        fun JsonObject.structured() = this["structuredContent"]!!.jsonObject
        fun JsonObject.objects() = structured()["objects"]!!.jsonArray.map { it.jsonObject }

        val info = client.tool("package_info").structured()
        assertEquals(pkg.versionHash, info["versionHash"]!!.jsonPrimitive.content)
        assertEquals("snark-journal-se", info["profile"]!!.jsonPrimitive.content)
        assertEquals(pkg.document.fragments.size, info["fragments"]!!.jsonArray.size)

        // a figure is found in the list, read by its key and traced back to the fragments that refer to it
        val figures = client.tool("list_objects", buildJsonObject { put("type", "figure") }).objects()
        assertEquals(3, figures.size)
        val key = figures.first()["key"]!!.jsonPrimitive.content
        val figure = client.tool("get_object", buildJsonObject { put("key", key); put("format", "html") }).structured()
        assertContains(figure["content"]!!.jsonPrimitive.content, "id=\"$key\"")
        assertEquals(key, figure["node"]!!.jsonObject["key"]!!.jsonPrimitive.content)
        val users = client.tool("find_references", buildJsonObject { put("key", key) }).objects()
        assertTrue(users.isNotEmpty() && users.all { it["type"]!!.jsonPrimitive.content == "fragment" })
        // a fragment is read as its Markdown source
        val fragment = client.tool("get_object", buildJsonObject { put("key", users.first()["key"]!!) }).structured()
        assertEquals("source", fragment["format"]!!.jsonPrimitive.content)
        assertContains(fragment["content"]!!.jsonPrimitive.content, "ref(\"$key\")")

        assertEquals(74, client.tool("get_bibliography").structured()["entries"]!!.jsonArray.size)
        val requirements = client.tool("profile_requirements").structured()
        assertContains(requirements["required"]!!.jsonArray.map { it.jsonPrimitive.content }, "title.en")
        assertEquals(
            "Figure",
            requirements["counters"]!!.jsonObject["figure"]!!.jsonObject["prefix"]!!.jsonObject["en"]!!.jsonPrimitive.content
        )

        // a failure is an error result with the message: an unknown key, then a call without the right
        val unknown = client.tool("get_object", buildJsonObject { put("key", "fig-missing") })
        assertEquals("true", unknown["isError"]!!.jsonPrimitive.content)
        scopes = emptySet()
        val denied = client.tool("package_info")
        assertEquals("true", denied["isError"]!!.jsonPrimitive.content)
        assertContains(denied["content"]!!.jsonArray.first().jsonObject["text"]!!.jsonPrimitive.content, "`package.read`")

        // every call is in the event log
        assertEquals(9, events.events.size)
        assertEquals(listOf(Event.ERROR, Event.DENIED), events.events.takeLast(2).map { it.outcome })
        server.close()
    }
}
