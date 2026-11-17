package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.clikt.parameters.types.restrictTo
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import space.kscience.dataforge.context.request
import space.kscience.snark.agents.FileEventLog
import space.kscience.snark.agents.SnarkAgents
import space.kscience.snark.agents.packageMcp
import space.kscience.snark.agents.packageServer
import space.kscience.snark.agents.serveStdio
import space.kscience.snark.pkg.PackageReadException
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.isDirectory

// LLM generated code: the `snark mcp` command (R0-11 T5)

/** The address the HTTP server listens on: only local clients. */
internal const val MCP_HOST: String = "127.0.0.1"

/**
 * `snark mcp [DIR] [--http <port>] [--profile <path>] [--events <file>]`: the package server. Its tools are the
 * operations of the catalog; the package is read again when its files change, and every call is written to the
 * event log. Messages go to the error stream: in stdio mode the standard output carries the protocol only.
 */
internal class McpCommand(private val terminal: Terminal) : CliktCommand(name = "mcp") {
    val directory: Path by argument("DIR", help = "The package directory").path().default(Path("."))
    val http: Int? by option("--http", help = "Serve over HTTP at http://$MCP_HOST:<port>/mcp instead of stdio")
        .int().restrictTo(1..65535)
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val events: Path? by option("--events", help = "The event log, .snark/events.jsonl of the package by default").path()

    override fun help(context: Context): String =
        "Serve the package to AI agents over MCP: its tools read, check and build the package."

    override fun run() {
        val root = directory.toAbsolutePath().normalize()
        if (!root.isDirectory()) throw UsageError("'$directory' is not a directory.")
        // in stdio mode the standard output is the protocol: libraries that print to it (kotlin-logging does when
        // it starts) are sent to the error stream, and the protocol keeps the original stream of the terminal
        if (http == null && terminal.stdout === System.out) System.setOut(System.err)
        val context = terminal.context()
        // the package is read at the start, so a directory that is not a package is reported before a client comes
        val live = try {
            packageServer(context, root, profile, FileEventLog(events?.toAbsolutePath() ?: root.resolve(FileEventLog.DEFAULT_PATH))) {
                terminal.err(it + "\n")
            }
        } catch (e: PackageReadException) {
            throw UsageError(e.message ?: "Not a package: $directory")
        }
        val pkg = live.context().pkg
        val runner = context.request(SnarkAgents).runner()

        val port = http
        if (port == null) {
            if (!terminal.quiet) terminal.err("Serving package ${pkg.descriptor.id} over stdio.\n")
            runBlocking {
                runner.serveStdio(
                    terminal.stdin.asSource().buffered(), terminal.stdout.asSink().buffered(), renderContext = context,
                ) {
                    live.context()
                }
            }
        } else {
            val server = embeddedServer(CIO, host = MCP_HOST, port = port) {
                packageMcp(runner, renderContext = context) { live.context() }
            }
            if (!terminal.quiet) terminal.err("Serving package ${pkg.descriptor.id} at http://$MCP_HOST:$port/mcp; stop with Ctrl+C.\n")
            server.start(wait = true)
        }
    }
}
