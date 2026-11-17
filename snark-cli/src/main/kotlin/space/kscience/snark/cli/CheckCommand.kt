package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.split
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.path
import space.kscience.snark.agents.CHECK_SCOPE
import space.kscience.snark.agents.CheckInput
import space.kscience.snark.check.CheckReportData
import space.kscience.snark.check.toHtml
import space.kscience.snark.check.toJson
import space.kscience.snark.check.toReport
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

// LLM generated code: the `snark check` command (R0-10 T4)

/** Names of the report files in the report directory. */
internal const val JSON_REPORT: String = "check-report.json"
internal const val HTML_REPORT: String = "check-report.html"

/** `snark check [DIR] [--profile <path>] [--offline] [--report <dir>] [--format json,html]`. */
internal class CheckCommand(private val terminal: Terminal) : CliktCommand(name = "check") {
    val directory: Path by argument("DIR", help = "The package directory").path().default(Path("."))
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val events: Path? by option("--events", help = "The event log, .snark/events.jsonl of the package by default").path()
    val offline: Boolean by option("--offline", help = "Do not run the checks that need the network").flag()
    val report: Path? by option("--report", help = "The report directory, build/snark of the package by default").path()
    val formats: List<String> by option("--format", help = "Report formats, comma-separated: json, html (both by default)")
        .choice("json", "html").split(",").default(listOf("json", "html"))

    override fun help(context: Context): String =
        "Check the package for the journal: manifest, structure, references, artifacts and declarations."

    val json: Boolean by option("--json", help = "Print one JSON document to stdout; messages go to stderr").flag()

    // with --json the standard output carries the document only
    private fun say(text: String) = if (json) terminal.err(text) else terminal.out(text)

    override fun run() {
        val session = PackageSession(terminal, directory, profile, setOf(CHECK_SCOPE), events)
        val data = session.run("package.check", CheckInput(offline = offline), CheckInput.serializer(), CheckReportData.serializer())

        // the reports are written from the result of the operation, so they are those an agent gets
        val directory = (report ?: session.operationContext.buildDirectory).toAbsolutePath().normalize().createDirectories()
        val report = data.toReport()
        val files = formats.distinct().sorted().map { format ->
            when (format) {
                "json" -> directory.resolve(JSON_REPORT).apply { writeText(report.toJson()) }
                else -> directory.resolve(HTML_REPORT).apply { writeText(report.toHtml()) }
            }
        }

        data.results.forEach { session.report(it.severity, it.code, it.message, it.location?.fragment, it.location?.line, it.hint) }
        if (!terminal.quiet) {
            val summary = data.summary
            say(
                "Checked ${data.packageId}: ${summary["error"] ?: 0} errors, ${summary["warning"] ?: 0} warnings, " +
                        "${summary["not_run"] ?: 0} not run; level ${data.level}.\n"
            )
            files.forEach { say("Report: $it\n") }
        }
        // the document is the report, as `check-report.json` has it
        if (json) terminal.out(report.toJson())
        if ((data.summary["error"] ?: 0) > 0) throw ProgramResult(ExitCode.ERRORS)
    }
}
