package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.path
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import space.kscience.dataforge.context.request
import space.kscience.snark.agents.Actor
import space.kscience.snark.agents.ActorKind
import space.kscience.snark.agents.BUILD_SCOPE
import space.kscience.snark.agents.BuildDiagnostic
import space.kscience.snark.agents.BuildFormat
import space.kscience.snark.agents.BuildInput
import space.kscience.snark.agents.BuildResult
import space.kscience.snark.agents.MemoryEventLog
import space.kscience.snark.agents.OperationContext
import space.kscience.snark.agents.SnarkAgents
import space.kscience.snark.agents.serialName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.PackageReadException
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import kotlin.io.path.Path

// LLM generated code: the `snark build` command (R0-10 T3)

/** Diagnostic codes that mean a required external tool is not available: the exit code is [ExitCode.INTERNAL]. */
internal val TOOL_MISSING_CODES: Set<String> = setOf("pdf.engine.missing")

/** One line of a diagnostic, `error ref.unknown (model.intro:12): message`, and its hint on the next line. */
internal fun BuildDiagnostic.format(): String {
    val place = fragment?.let { " ($it${line?.let { l -> ":$l" } ?: ""})" } ?: ""
    return "$severity $code$place: $message" + (hint?.let { "\n  hint: $it" } ?: "")
}

/** `snark build [DIR] --format html,pdf,jats [--out <dir>] [--profile <path>] [--strict/--no-strict]`. */
internal class BuildCommand(private val terminal: Terminal) : CliktCommand(name = "build") {
    val directory: Path by argument("DIR", help = "The package directory").path().default(Path("."))
    val formats: List<String>? by option("--format", help = "Formats to build, comma-separated: html, pdf, jats (all by default)")
        .choice(*BuildFormat.entries.map { it.serialName }.toTypedArray()).split(",")
    val out: Path? by option("--out", help = "The output directory, build/snark of the package by default").path()
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val strict: Boolean by option("--strict", help = "A reference to an unknown label is an error (the default)")
        .flag("--no-strict", default = true)

    override fun help(context: Context): String =
        "Build the package: the static HTML article, the PDF and the JATS XML, with MANIFEST.sha256 and build-manifest.json."

    override fun run() {
        val context = terminal.context()
        val pkg = try {
            context.request(SnarkHtml).readPackage(directory.toAbsolutePath().normalize())
        } catch (e: PackageReadException) {
            throw UsageError(e.message ?: "Not a package: $directory")
        }
        val lookup = pkg.findProfile(explicit = profile)
        lookup.warning?.let { if (!terminal.quiet) terminal.err("warning ${it.code}: ${it.message}\n") }

        val actor = Actor(ActorKind.HUMAN, System.getProperty("user.name") ?: "user", scopes = setOf(BUILD_SCOPE))
        var session = OperationContext(pkg, lookup.profile, actor, MemoryEventLog())
        out?.let { session = session.withBuildDirectory(it.toAbsolutePath().normalize()) }
        val input = BuildInput(formats?.map { name -> BuildFormat.entries.first { it.serialName == name } }?.distinct(), strict)

        // the command calls the operation of the catalog, as the MCP tool does
        val runner = context.request(SnarkAgents).runner()
        val result = runBlocking {
            Json.decodeFromJsonElement(
                BuildResult.serializer(),
                runner.run("package.build", session, Json.encodeToJsonElement(BuildInput.serializer(), input)),
            )
        }

        result.diagnostics.forEach { diagnostic ->
            val shown = diagnostic.severity == "error" || (!terminal.quiet && (terminal.verbose || diagnostic.severity == "warning"))
            if (shown) terminal.err(diagnostic.format() + "\n")
        }
        if (!terminal.quiet) {
            if (terminal.verbose) result.manifest.outputs.forEach { terminal.out("  ${it.path}\n") }
            val counts = result.manifest.diagnostics
            terminal.out(
                "Built ${result.manifest.outputs.size} files into ${result.directory}: " +
                        "${counts["ERROR"] ?: 0} errors, ${counts["WARNING"] ?: 0} warnings.\n"
            )
        }
        val code = when {
            result.diagnostics.any { it.code in TOOL_MISSING_CODES } -> ExitCode.INTERNAL
            result.errors -> ExitCode.ERRORS
            else -> ExitCode.OK
        }
        if (code != ExitCode.OK) throw ProgramResult(code)
    }
}
