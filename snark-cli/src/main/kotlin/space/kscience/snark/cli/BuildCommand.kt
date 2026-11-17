package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.path
import space.kscience.snark.agents.BUILD_SCOPE
import space.kscience.snark.agents.BuildFormat
import space.kscience.snark.agents.BuildInput
import space.kscience.snark.agents.BuildResult
import space.kscience.snark.agents.serialName
import java.nio.file.Path
import kotlin.io.path.Path

// LLM generated code: the `snark build` command (R0-10 T3)

/** Diagnostic codes that mean a required external tool is not available: the exit code is [ExitCode.INTERNAL]. */
internal val TOOL_MISSING_CODES: Set<String> = setOf("pdf.engine.missing")

/** `snark build [DIR] --format html,pdf,jats [--out <dir>] [--profile <path>] [--strict/--no-strict]`. */
internal class BuildCommand(private val terminal: Terminal) : CliktCommand(name = "build") {
    val directory: Path by argument("DIR", help = "The package directory").path().default(Path("."))
    val formats: List<String>? by option("--format", help = "Formats to build, comma-separated: html, pdf, jats (all by default)")
        .choice(*BuildFormat.entries.map { it.serialName }.toTypedArray()).split(",")
    val out: Path? by option("--out", help = "The output directory, build/snark of the package by default").path()
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val events: Path? by option("--events", help = "The event log, .snark/events.jsonl of the package by default").path()
    val strict: Boolean by option("--strict", help = "A reference to an unknown label is an error (the default)")
        .flag("--no-strict", default = true)

    override fun help(context: Context): String =
        "Build the package: the static HTML article, the PDF and the JATS XML, with MANIFEST.sha256 and build-manifest.json."

    val json: Boolean by option("--json", help = "Print one JSON document to stdout; messages go to stderr").flag()

    // with --json the standard output carries the document only
    private fun say(text: String) = if (json) terminal.err(text) else terminal.out(text)

    override fun run() {
        val session = PackageSession(terminal, directory, profile, setOf(BUILD_SCOPE), events)
        out?.let { session.operationContext = session.operationContext.withBuildDirectory(it.toAbsolutePath().normalize()) }
        val input = BuildInput(formats?.map { name -> BuildFormat.entries.first { it.serialName == name } }?.distinct(), strict)
        val result = session.run("package.build", input, BuildInput.serializer(), BuildResult.serializer())

        result.diagnostics.forEach { session.report(it.severity, it.code, it.message, it.fragment, it.line, it.hint) }
        if (!terminal.quiet) {
            if (terminal.verbose) result.manifest.outputs.forEach { say("  ${it.path}\n") }
            val counts = result.manifest.diagnostics
            say(
                "Built ${result.manifest.outputs.size} files into ${result.directory}: " +
                        "${counts["ERROR"] ?: 0} errors, ${counts["WARNING"] ?: 0} warnings.\n"
            )
        }
        if (json) terminal.out(cliJson.encodeToString(BuildResult.serializer(), result) + "\n")
        val code = when {
            result.diagnostics.any { it.code in TOOL_MISSING_CODES } -> ExitCode.INTERNAL
            result.errors -> ExitCode.ERRORS
            else -> ExitCode.OK
        }
        if (code != ExitCode.OK) throw ProgramResult(code)
    }
}
