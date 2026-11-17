package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.int
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.clikt.parameters.types.restrictTo
import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import space.kscience.snark.agents.FileEventLog
import space.kscience.snark.agents.PackageWatcher
import space.kscience.snark.agents.packagePreview
import space.kscience.snark.agents.packageServer
import space.kscience.snark.pkg.PackageReadException
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.isDirectory

// LLM generated code: the `snark preview` command (R0-10 T6)

/** `snark preview [DIR] [--port 8080] [--profile <path>] [--events <file>]`: the article while it is written. */
internal class PreviewCommand(private val terminal: Terminal) : CliktCommand(name = "preview") {
    val directory: Path by argument("DIR", help = "The package directory").path().default(Path("."))
    val port: Int by option("--port", help = "The port at http://127.0.0.1").int().restrictTo(1..65535).default(8080)
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val events: Path? by option("--events", help = "The event log, .snark/events.jsonl of the package by default").path()

    override fun help(context: Context): String =
        "Serve the article locally and reload the page when a file of the package changes."

    override fun run() {
        val root = directory.toAbsolutePath().normalize()
        if (!root.isDirectory()) throw UsageError("'$directory' is not a directory.")
        val context = terminal.context()
        val live = try {
            packageServer(context, root, profile, FileEventLog(events?.toAbsolutePath() ?: root.resolve(FileEventLog.DEFAULT_PATH))) {
                terminal.err(it + "\n")
            }
        } catch (e: PackageReadException) {
            throw UsageError(e.message ?: "Not a package: $directory")
        }
        val server = embeddedServer(CIO, host = PREVIEW_HOST, port = port) {
            packagePreview(live, context, PackageWatcher(root).changes())
        }
        if (!terminal.quiet) {
            terminal.err("Previewing ${live.context().pkg.descriptor.id} at http://$PREVIEW_HOST:$port/; stop with Ctrl+C.\n")
        }
        server.start(wait = true)
    }

    companion object {
        /** The preview is for the author on this computer only. */
        const val PREVIEW_HOST: String = "127.0.0.1"
    }
}
