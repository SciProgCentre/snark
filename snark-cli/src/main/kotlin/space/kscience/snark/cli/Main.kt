package space.kscience.snark.cli

import space.kscience.snark.agents.snarkContext
import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.core.subcommands
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.versionOption
import space.kscience.snark.check.CheckReport
import kotlin.system.exitProcess

// LLM generated code: the snark command and its exit codes (R0-10 T1)

/** Exit codes of `snark`. */
public object ExitCode {
    /** Success, no errors. */
    public const val OK: Int = 0

    /** A check or a build found an `ERROR`. */
    public const val ERRORS: Int = 1

    /** Wrong arguments. */
    public const val USAGE: Int = 2

    /** An internal error or a required external tool is not available. */
    public const val INTERNAL: Int = 3
}

/** The version of SNARK, as the check reports name it: `0.3.0`. */
public val SNARK_VERSION: String get() = CheckReport.TOOL.removePrefix("snark-").removePrefix("snark")

/**
 * Where the commands write and what they work with: [out] and [err] get the messages, [context] creates the
 * DataForge context of a package, [stdin] and [stdout] carry the protocol of `snark mcp`. Tests replace them.
 */
internal class Terminal(
    val out: (String) -> Unit,
    val err: (String) -> Unit,
    val context: () -> space.kscience.dataforge.context.Context,
    val stdin: java.io.InputStream = System.`in`,
    val stdout: java.io.OutputStream = System.out,
) {
    var verbose: Boolean = false
    var quiet: Boolean = false
}

/** The `snark` command; the subcommands are added by the tasks of R0-10 and R0-11. */
internal class SnarkCommand(private val terminal: Terminal) : CliktCommand(name = "snark") {
    val verbose by option("--verbose", help = "Print more details").flag()
    val quiet by option("--quiet", help = "Print only errors").flag()

    init {
        versionOption(SNARK_VERSION.ifEmpty { "unknown" }, names = setOf("--version"))
        subcommands(
            InitCommand(terminal), CheckCommand(terminal), BuildCommand(terminal), PreviewCommand(terminal), McpCommand(terminal),
            AgentCommand(terminal), GraphCommand(terminal), ImpactCommand(terminal), BasisCommand(terminal), CompareCommand(terminal),
        )
    }

    override fun help(context: Context): String = "Create, check, build and preview an article package."

    override val invokeWithoutSubcommand: Boolean = true

    override fun run() {
        terminal.verbose = verbose
        terminal.quiet = quiet
        if (currentContext.invokedSubcommand == null) terminal.out(getFormattedHelp() + "\n")
    }
}

/**
 * Runs `snark` with [args] and returns its exit code; messages go to [out] and [err], packages are read in the
 * [context]. Help and `--version` are a
 * success, wrong arguments give [ExitCode.USAGE], an unexpected failure [ExitCode.INTERNAL].
 */
internal fun runSnark(
    args: List<String>,
    out: (String) -> Unit = { print(it) },
    err: (String) -> Unit = { System.err.print(it) },
    context: () -> space.kscience.dataforge.context.Context = { snarkContext() },
    stdin: java.io.InputStream = System.`in`,
    stdout: java.io.OutputStream = System.out,
): Int {
    val command = SnarkCommand(Terminal(out, err, context, stdin, stdout))
    return try {
        command.parse(args)
        ExitCode.OK
    } catch (e: CliktError) {
        val message = command.getFormattedHelp(e)
        if (message != null) (if (e.printError) err else out)(message + "\n")
        if (e is UsageError) ExitCode.USAGE else e.statusCode
    } catch (e: Exception) {
        err("Internal error: ${e.message ?: e}\n")
        ExitCode.INTERNAL
    }
}

public fun main(args: Array<String>) {
    exitProcess(runSnark(args.toList()))
}
