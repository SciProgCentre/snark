package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import space.kscience.snark.agents.AgentManifest
import space.kscience.snark.agents.TraceMetrics
import java.nio.file.Path
import kotlin.io.path.isRegularFile

// LLM generated code: the `snark agent` commands (R0-11 T7)

/** `snark agent <command>`: agent manifests and traces. */
internal class AgentCommand(terminal: Terminal) : CliktCommand(name = "agent") {
    init {
        subcommands(ValidateAgentCommand(terminal), TraceReportCommand(terminal))
    }

    override fun help(context: Context): String = "Work with agent manifests (agent.yaml) and traces (event logs)."

    override fun run() = Unit
}

/** `snark agent validate <file>`: the problems of an agent manifest; the exit code is 1 if it is not valid. */
internal class ValidateAgentCommand(private val terminal: Terminal) : CliktCommand(name = "validate") {
    val file: Path by argument("FILE", help = "The agent manifest, agent.yaml").path()

    override fun help(context: Context): String =
        "Check an agent manifest against snark.agent/v0: required fields, kinds, roles, rights and connections."

    override fun run() {
        if (!file.isRegularFile()) throw UsageError("'$file' is not a file.")
        val manifest = AgentManifest.read(file)
        // reserved rights are information the author of the agent needs, so they are shown without --verbose
        manifest.diagnostics.forEach { d ->
            val shown = d.severity.name == "ERROR" || (!terminal.quiet && d.severity.name in setOf("WARNING", "INFO"))
            if (shown) terminal.err(
                formatDiagnostic(d.severity.name.lowercase(), d.code, d.message, d.location?.fragment, d.location?.line, d.hint) + "\n"
            )
        }
        if (!terminal.quiet) {
            val errors = manifest.diagnostics.count { it.severity.name == "ERROR" }
            terminal.out(
                if (manifest.valid) "$file: valid ${manifest.kind ?: "agent"} '${manifest.id}'.\n"
                else "$file: not valid, $errors errors.\n"
            )
        }
        if (!manifest.valid) throw ProgramResult(ExitCode.ERRORS)
    }
}

// LLM generated code: the `snark agent trace-report` command (R0-11 T9)

/** `snark agent trace-report <file> [--json]`: the metrics of a trace, an event log in JSON Lines. */
internal class TraceReportCommand(private val terminal: Terminal) : CliktCommand(name = "trace-report") {
    val file: Path by argument("FILE", help = "The trace: an event log, such as .snark/events.jsonl").path()
    val json: Boolean by option("--json", help = "Print one JSON document to stdout").flag()

    override fun help(context: Context): String =
        "Report the metrics of a trace: provenance coverage, evidence closure, time to result and human actions."

    override fun run() {
        if (!file.isRegularFile()) throw UsageError("'$file' is not a file.")
        val metrics = try {
            TraceMetrics.of(file)
        } catch (e: kotlinx.serialization.SerializationException) {
            throw UsageError("'$file' is not an event log: ${e.message}")
        }
        if (json) {
            terminal.out(cliJson.encodeToString(TraceMetrics.serializer(), metrics) + "\n")
            return
        }
        fun share(value: Double?, count: Int, what: String) =
            value?.let { "${Math.round(it * 100)}% ($count of ${metrics.claims} claims $what)" } ?: "no claims"
        val human = metrics.humanActionTypes.entries.joinToString { (type, count) -> "$type $count" }
        terminal.out(
            """
            Trace $file: ${metrics.events} events, ${metrics.claims} claims.
              provenance coverage: ${share(metrics.provenanceCoverage, metrics.anchoredClaims, "anchored")}
              evidence closure: ${share(metrics.evidenceClosure, metrics.closedClaims, "closed")}
              time to result: ${metrics.timeToResultMs?.let { "${it / 1000.0} s" } ?: "no output"}
              human actions: ${metrics.humanActions}${if (human.isEmpty()) "" else " ($human)"}
            """.trimIndent() + "\n"
        )
    }
}
