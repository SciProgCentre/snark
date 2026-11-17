package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.CliktError
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.parse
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

/** The `snark` command; the subcommands are added by the tasks of R0-10 and R0-11. */
internal class SnarkCommand : CliktCommand(name = "snark") {
    val verbose by option("--verbose", help = "Print more details").flag()
    val quiet by option("--quiet", help = "Print only errors").flag()

    init {
        versionOption(SNARK_VERSION.ifEmpty { "unknown" }, names = setOf("--version"))
    }

    override fun help(context: Context): String = "Create, check, build and preview an article package."

    override val invokeWithoutSubcommand: Boolean = true

    override fun run() {
        if (currentContext.invokedSubcommand == null) echo(getFormattedHelp())
    }
}

/**
 * Runs `snark` with [args] and returns its exit code; messages go to [out] and [err]. Help and `--version` are a
 * success, wrong arguments give [ExitCode.USAGE], an unexpected failure [ExitCode.INTERNAL].
 */
internal fun runSnark(
    args: List<String>,
    out: (String) -> Unit = { print(it) },
    err: (String) -> Unit = { System.err.print(it) },
): Int {
    val command = SnarkCommand()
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
