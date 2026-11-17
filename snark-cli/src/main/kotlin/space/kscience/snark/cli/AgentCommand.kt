package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.types.path
import space.kscience.snark.agents.AgentManifest
import java.nio.file.Path
import kotlin.io.path.isRegularFile

// LLM generated code: the `snark agent` commands (R0-11 T7)

/** `snark agent <command>`: agent manifests; `trace-report` comes with R0-11 T9. */
internal class AgentCommand(terminal: Terminal) : CliktCommand(name = "agent") {
    init {
        subcommands(ValidateAgentCommand(terminal))
    }

    override fun help(context: Context): String = "Work with agent manifests (agent.yaml)."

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
