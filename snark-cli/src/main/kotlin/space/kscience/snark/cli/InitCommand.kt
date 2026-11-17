package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.path
import space.kscience.snark.agents.InitException
import space.kscience.snark.agents.InitOptions
import space.kscience.snark.agents.SnarkCommands
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ProfileReadException
import java.nio.file.Path
import kotlinx.serialization.Serializable
import space.kscience.dataforge.context.request
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.readPackage
import kotlin.io.path.Path
import kotlin.io.path.isDirectory

// LLM generated code: the `snark init` command (R0-10 T5; --json of R0-11 T6)

/** `snark init [DIR] --profile <id|path> [--id <package-id>] [--lang ru] [--force]`. */
internal class InitCommand(private val terminal: Terminal) : CliktCommand(name = "init") {
    val directory: Path by argument("DIR", help = "The directory of the new package").path().default(Path("."))
    val profile: String by option(
        "--profile", help = "The journal profile: its directory, or its identifier looked up as for a package",
    ).required()
    val id: String? by option("--id", help = "The package identifier, the directory name by default")
    val language: String? by option("--lang", help = "The main language of the package, the template's by default")
    val force: Boolean by option("--force", help = "Create the package in a directory that is not empty").flag()

    override fun help(context: Context): String = "Create an article package from the template of a journal profile."

    val json: Boolean by option("--json", help = "Print one JSON document to stdout; messages go to stderr").flag()

    // with --json the standard output carries the document only
    private fun say(text: String) = if (json) terminal.err(text) else terminal.out(text)

    override fun run() {
        val target = directory.toAbsolutePath().normalize()
        val journal = try {
            val path = Path(profile)
            if (path.isDirectory()) JournalProfile.read(path)
            else JournalProfile.find(profile, target).also { lookup ->
                lookup.warning?.let { throw UsageError("The journal profile '$profile' is not found. ${it.hint}") }
            }.profile
        } catch (e: ProfileReadException) {
            throw UsageError(e.message ?: "The journal profile '$profile' can't be read.")
        }
        val root = try {
            SnarkCommands.init(target, journal, InitOptions(id, language, force))
        } catch (e: InitException) {
            throw UsageError(e.message ?: "The package can't be created.")
        }
        if (!terminal.quiet) {
            val shown = directory.toString()
            say(
                """
                Created a package for the journal '${journal.id}' in $root.
                Next steps:
                  1. Fill in document.yaml: title, abstract, keywords, contributors, declarations.
                  2. Write the text in the files listed in `fragments` and the sources in the bibliography.
                  3. snark check $shown --profile $profile
                  4. snark build $shown --profile $profile

                """.trimIndent()
            )
        }
        if (json) {
            val pkg = terminal.context().request(SnarkHtml).readPackage(root)
            val result = InitResult(
                schemaVersion = 1,
                directory = root.toString(), packageId = pkg.descriptor.id, profile = journal.id,
                versionHash = pkg.versionHash, files = pkg.files.map { it.path },
            )
            terminal.out(cliJson.encodeToString(InitResult.serializer(), result) + "\n")
        }
    }
}

/**
 * The result of `snark init --json`, `docs/schemas/snark-init.schema.json`.
 *
 * @param directory the package directory
 * @param files the files of the new package version, by path
 */
@Serializable
internal data class InitResult(
    val schemaVersion: Int,
    val directory: String,
    val packageId: String,
    val profile: String,
    val versionHash: String,
    val files: List<String>,
)
