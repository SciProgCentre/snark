package space.kscience.snark.cli

import io.modelcontextprotocol.kotlin.sdk.client.Client
import io.modelcontextprotocol.kotlin.sdk.client.StdioClientTransport
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.snark.agents.SnarkAgents
import space.kscience.snark.html.SnarkHtml
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

// LLM generated code: the test of `snark mcp` over stdio (R0-11 T5)
class McpCommandTest {

    @Test
    fun aClientSeesTheToolsAndTheCurrentVersion(@TempDir root: Path) = runBlocking {
        root.resolve("document.yaml").writeText("id: mcp-test\nfragments:\n  - { type: data, name: body }\n")
        root.resolve("body.md").writeText("First text.\n")

        // the command reads the client from its standard input and answers on its standard output
        val clientOut = PipedOutputStream()
        val serverOut = PipedOutputStream()
        val serverIn = PipedInputStream(clientOut, 1 shl 20)
        val clientIn = PipedInputStream(serverOut, 1 shl 20)
        val messages = StringBuilder()
        val exit = CompletableFuture.supplyAsync {
            runSnark(
                listOf("mcp", root.toString()), { messages.append(it) }, { messages.append(it) },
                { Context { plugin(SnarkHtml); plugin(SnarkAgents) } }, serverIn, serverOut,
            ).also { serverOut.close() }
        }

        val client = Client(Implementation(name = "test", version = "0"))
        client.connect(StdioClientTransport(clientIn.asSource().buffered(), clientOut.asSink().buffered()))
        val tools = client.listTools().tools.map { it.name }
        assertTrue(tools.containsAll(listOf("package_info", "check", "build")), tools.toString())

        fun hash(info: io.modelcontextprotocol.kotlin.sdk.types.CallToolResult) =
            info.structuredContent!!["versionHash"]!!.jsonPrimitive.content
        val first = hash(client.callTool("package_info", emptyMap()))
        // the author edits the package while the server runs: the next call sees the new version
        root.resolve("body.md").writeText("Second text.\n")
        val second = hash(client.callTool("package_info", emptyMap()))
        assertNotEquals(first, second)
        assertEquals(second, hash(client.callTool("package_info", emptyMap())))

        // closing the client ends the session and the command
        client.close()
        assertEquals(ExitCode.OK, exit.get(30, TimeUnit.SECONDS))
        assertTrue("Serving package mcp-test over stdio." in messages, messages.toString())
    }
}
