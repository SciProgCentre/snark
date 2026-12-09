package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.path
import space.kscience.snark.agents.CompareInput
import space.kscience.snark.agents.VersionComparison
import space.kscience.snark.agents.toMarkdown
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipInputStream
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.inputStream
import kotlin.io.path.isDirectory
import kotlin.io.path.outputStream

// LLM generated code: the `snark compare` command (R1-13 T3)

/**
 * `snark compare <old> [NEW] [--profile <path>] [--old-profile <path>] [--format text|md] [--json]`: the operation
 * `version.compare`. `--format md` prints the report for the author in the language of the package.
 */
internal class CompareCommand(private val terminal: Terminal) : CliktCommand(name = "compare") {
    val old: String by argument("OLD", help = "The old version: a package directory or a git reference, such as HEAD~1")
    val directory: Path by argument("NEW", help = "The package directory of the new version").path().default(Path("."))
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val oldProfile: Path? by option("--old-profile", help = "The journal profile directory of the old version").path()
    val events: Path? by option("--events", help = "The event log, .snark/events.jsonl of the package by default").path()
    val format: String by option("--format", help = "text (default) or md: the report for the author in Markdown")
        .choice("text", "md").default("text")
    val json: Boolean by option("--json", help = "Print one JSON document to stdout; messages go to stderr").flag()

    override fun help(context: Context): String =
        "Compare an old version of the package with the new one: the changed nodes, the class of the edit and its impact."

    override fun run() {
        val session = PackageSession(terminal, directory, profile, setOf("package.read"), events)
        val temporary = Files.createTempDirectory("snark-compare")
        try {
            val input = Path(old).takeIf { it.isDirectory() }
                ?.let { CompareInput(it.toAbsolutePath().normalize().toString(), oldProfile?.toAbsolutePath()?.toString()) }
                ?: fromGit(old, session.operationContext.pkg.root, session.operationContext.profile.root, temporary)
            val result = session.run("version.compare", input, CompareInput.serializer(), VersionComparison.serializer())
            result.newViolations.forEach { session.report(it.severity, it.code, it.message, it.fragment, it.line, it.hint) }
            when {
                json -> terminal.out(cliJson.encodeToString(VersionComparison.serializer(), result) + "\n")
                format == "md" -> terminal.out(result.toMarkdown(session.operationContext.pkg.descriptor.language))
                else -> print(result)
            }
        } finally {
            Files.walk(temporary).use { paths -> paths.sorted(Comparator.reverseOrder()).toList() }.forEach(Files::delete)
        }
    }

    private fun print(result: VersionComparison) {
        terminal.out("Compared ${result.old}\n    with ${result.new}\n")
        val revisionClass = result.revisionClass ?: when {
            result.newViolations.isNotEmpty() -> "none: the edit makes a node rest on evidence of a lower kind"
            else -> "none: no node changed"
        }
        terminal.out("Class: $revisionClass\n")
        terminal.out("Changed nodes (${result.delta.size}):\n")
        result.delta.forEach { terminal.out("  ${it.change} ${it.key} (${it.type}, ${it.kind ?: "no kind"})\n") }
        terminal.out("Impact: ${result.impact.size} nodes.\n")
    }

    /**
     * The version [reference] of the package in [packageRoot] and of its profile in [profileRoot], if the profile is in
     * the same git repository, unpacked into [temporary] with `git archive`.
     */
    private fun fromGit(reference: String, packageRoot: Path, profileRoot: Path?, temporary: Path): CompareInput {
        fun git(directory: Path, vararg args: String): String {
            val process = ProcessBuilder(listOf("git", "-C", directory.toString()) + args).redirectErrorStream(true).start()
            val output = process.inputStream.bufferedReader().readText()
            if (process.waitFor() != 0) throw UsageError("'$reference' is neither a package directory nor a git reference: ${output.trim()}")
            return output
        }
        val top = Path(git(packageRoot, "rev-parse", "--show-toplevel").trim()).toRealPath()
        fun inRepository(path: Path) = path.toRealPath().takeIf { it.startsWith(top) }?.let { top.relativize(it).joinToString("/") }
        val packagePath = inRepository(packageRoot) ?: throw UsageError("The package is not in the git repository $top.")
        val profilePath = profileRoot?.takeIf { it.exists() }?.let(::inRepository)
        val archive = temporary.resolve("old.zip")
        // paths are given from the top of the repository
        git(top, *(listOf("archive", "--format=zip", "-o", archive.toString(), reference, "--", packagePath.ifEmpty { "." }) + listOfNotNull(profilePath)).toTypedArray())
        val tree = temporary.resolve("tree")
        ZipInputStream(archive.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                val target = tree.resolve(entry.name).normalize()
                require(target.startsWith(tree)) { "Unexpected path in the archive: ${entry.name}" }
                if (entry.isDirectory) target.createDirectories()
                else target.also { it.parent.createDirectories() }.outputStream().use { zip.copyTo(it) }
            }
        }
        return CompareInput(
            tree.resolve(packagePath).toString(),
            oldProfile?.toAbsolutePath()?.toString() ?: profilePath?.let { tree.resolve(it).toString() },
        )
    }
}
