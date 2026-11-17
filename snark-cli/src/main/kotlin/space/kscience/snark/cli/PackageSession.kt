package space.kscience.snark.cli

import com.github.ajalt.clikt.core.UsageError
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.agents.Actor
import space.kscience.snark.agents.ActorKind
import space.kscience.snark.agents.FileEventLog
import space.kscience.snark.agents.OperationContext
import space.kscience.snark.agents.SnarkAgents
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.PackageReadException
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path

// LLM generated code: what the package commands share (R0-10 T3, T4)

/**
 * A package opened by a command: the package in [directory] with its journal profile ([profile] or the one its
 * manifest names), and the person who runs the command with the [scopes] of the command. Operations write their
 * events to [events], by default `.snark/events.jsonl` of the package.
 */
internal class PackageSession(
    private val terminal: Terminal,
    directory: Path,
    profile: Path?,
    scopes: Set<String>,
    events: Path? = null,
) {
    val context: Context = terminal.context()

    var operationContext: OperationContext

    init {
        val pkg = try {
            context.request(SnarkHtml).readPackage(directory.toAbsolutePath().normalize())
        } catch (e: PackageReadException) {
            throw UsageError(e.message ?: "Not a package: $directory")
        }
        val lookup = pkg.findProfile(explicit = profile)
        lookup.warning?.let { if (!terminal.quiet) terminal.err("warning ${it.code}: ${it.message}\n") }
        val actor = Actor(ActorKind.HUMAN, System.getProperty("user.name") ?: "user", scopes = scopes)
        val log = FileEventLog(events ?: pkg.root.resolve(FileEventLog.DEFAULT_PATH))
        operationContext = OperationContext(pkg, lookup.profile, actor, log)
    }

    /** Runs the operation [id] of the catalog, as the MCP tool of the operation does. */
    fun <I, O> run(id: String, input: I, inputSerializer: KSerializer<I>, outputSerializer: KSerializer<O>): O {
        val runner = context.request(SnarkAgents).runner()
        return runBlocking {
            Json.decodeFromJsonElement(
                outputSerializer,
                runner.run(id, operationContext, Json.encodeToJsonElement(inputSerializer, input)),
            )
        }
    }

    /**
     * Prints a diagnostic to the error stream: errors always; warnings unless `--quiet`; other severities with
     * `--verbose`.
     */
    fun report(severity: String, code: String, message: String, fragment: String?, line: Int?, hint: String?) {
        val shown = severity == "error" || (!terminal.quiet && (terminal.verbose || severity == "warning"))
        if (shown) terminal.err(formatDiagnostic(severity, code, message, fragment, line, hint) + "\n")
    }
}

/** One line of a diagnostic, `error ref.unknown (model.intro:12): message`, and its hint on the next line. */
internal fun formatDiagnostic(severity: String, code: String, message: String, fragment: String?, line: Int?, hint: String?): String {
    val place = fragment?.let { " ($it${line?.let { l -> ":$l" } ?: ""})" } ?: ""
    return "$severity $code$place: $message" + (hint?.let { "\n  hint: $it" } ?: "")
}

/** The JSON of `--json` documents: indented, `null` values written, so that every field of the schema is present. */
internal val cliJson: Json = Json { prettyPrint = true }
