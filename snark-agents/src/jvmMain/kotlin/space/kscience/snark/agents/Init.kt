package space.kscience.snark.agents

import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.SNARK_IGNORE_FILE
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

// LLM generated code: creating a package from the template of a journal profile (R0-10 T5)

/**
 * @param id the package identifier; by default the name of the target directory, made a valid identifier
 * @param language the main language of the package; by default the one of the template
 * @param force write into a directory that is not empty; files of the template replace files with the same path
 */
public data class InitOptions(
    val id: String? = null,
    val language: String? = null,
    val force: Boolean = false,
)

/** The package can't be created: the reason is in the message. */
public class InitException(message: String) : RuntimeException(message)

/** Name of the template directory of a journal profile. */
public const val PROFILE_TEMPLATE: String = "template"

private val idFormat = Regex("[A-Za-z0-9][A-Za-z0-9._-]*")
private val languageFormat = Regex("[A-Za-z]{2,3}(-[A-Za-z0-9]{1,8})*")

/** Files that every new package has, unless the template has them. */
private val packageFiles = mapOf(
    // outputs and caches are never a part of the package
    ".gitignore" to "build/\n.snark/\n",
    // the version hash does not normalize line ends, so the repository keeps `\n` on every system
    ".gitattributes" to "* text=auto eol=lf\n*.png binary\n*.jpg binary\n*.jpeg binary\n*.gif binary\n*.pdf binary\n",
    SNARK_IGNORE_FILE to "# Files that are not a part of the package version, one pattern per line: `*.tmp`, `drafts/`.\n" +
            "# `build/`, `.snark/` and `.git/` are always left out.\n" +
            "# continuous integration of the repository, not a part of the article\n.github/\n",
)

/** A directory name turned into a package identifier: `My Article` → `my-article`. */
private fun identifierOf(name: String): String? =
    name.lowercase().replace(Regex("[^a-z0-9._-]+"), "-").trim('-', '.', '_').takeIf { idFormat.matches(it) }

/**
 * Sets the top-level [key] of a YAML manifest to [value], keeping the other lines and comments; a key that the
 * manifest does not have is added after the first block of comments.
 */
internal fun setManifestValue(manifest: String, key: String, value: String): String {
    val line = Regex("^${Regex.escape(key)}:.*$", RegexOption.MULTILINE)
    return if (line.containsMatchIn(manifest)) line.replaceFirst(manifest, "$key: $value")
    else {
        val lines = manifest.lines()
        val header = lines.takeWhile { it.startsWith("#") }.size
        (lines.take(header) + "$key: $value" + lines.drop(header)).joinToString("\n")
    }
}

/**
 * Creates a package in [target] from the `template/` directory of [profile]: copies its files, sets `id`, `profile`
 * and `language` in `document.yaml`, and adds `.gitignore`, `.gitattributes` and `.snarkignore`. Returns the
 * package directory.
 *
 * @throws InitException if the profile has no template, the template has no `document.yaml`, an identifier or a
 * language is not valid, or [target] is not empty and [InitOptions.force] is not set
 */
internal fun initPackage(target: Path, profile: JournalProfile, options: InitOptions): Path {
    val template = profile.root?.resolve(PROFILE_TEMPLATE)?.takeIf { it.isDirectory() }
        ?: throw InitException("The journal profile '${profile.id}' has no `$PROFILE_TEMPLATE` directory to create a package from.")
    if (!template.resolve("document.yaml").isRegularFile()) {
        throw InitException("The template of the journal profile '${profile.id}' has no `document.yaml`.")
    }
    val root = target.toAbsolutePath().normalize()
    if (root.exists() && !root.isDirectory()) throw InitException("'$root' is a file, not a directory.")
    if (root.isDirectory() && root.listDirectoryEntries().isNotEmpty() && !options.force) {
        throw InitException("The directory '$root' is not empty; use --force to create the package in it anyway.")
    }
    val id = options.id ?: identifierOf(root.name)
        ?: throw InitException("The directory name '${root.name}' is not a package identifier; give one with --id.")
    if (!idFormat.matches(id)) throw InitException("'$id' is not a package identifier: use letters, digits, `.`, `_` and `-`.")
    options.language?.let { if (!languageFormat.matches(it)) throw InitException("'$it' is not a language tag such as `ru` or `en`.") }

    root.createDirectories()
    Files.walk(template).use { paths -> paths.sorted().toList() }.forEach { source ->
        val copy = root.resolve(template.relativize(source).toString())
        if (source.isDirectory()) copy.createDirectories()
        else Files.copy(source, copy, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    }
    packageFiles.forEach { (name, text) -> root.resolve(name).let { if (!it.exists()) it.writeText(text) } }

    val manifest = root.resolve("document.yaml")
    var text = manifest.readText()
    text = setManifestValue(text, "id", id)
    text = setManifestValue(text, "profile", profile.id)
    options.language?.let { text = setManifestValue(text, "language", it) }
    manifest.writeText(text)
    return root
}
