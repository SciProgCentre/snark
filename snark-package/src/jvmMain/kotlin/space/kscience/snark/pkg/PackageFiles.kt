package space.kscience.snark.pkg

import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.text.Normalizer
import kotlin.io.path.exists
import kotlin.io.path.fileSize
import kotlin.io.path.inputStream
import kotlin.io.path.isRegularFile
import kotlin.io.path.readLines

/**
 * A file of a package.
 *
 * @param path path relative to the package directory, with `/` separators, in Unicode NFC
 * @param sha256 SHA-256 of the file bytes, lowercase hex
 * @param size size in bytes
 */
public data class PackageFile(val path: String, val sha256: String, val size: Long)

/** Name of the file with exclusion patterns in the package directory. */
public const val SNARK_IGNORE_FILE: String = ".snarkignore"

// directories that never belong to a package version
private val defaultIgnorePatterns = listOf(".git/", ".snark/", "build/")

private fun sha256(): MessageDigest = MessageDigest.getInstance("SHA-256")

private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

// paths are ordered by their UTF-8 bytes, compared as unsigned values
private val utf8Order = Comparator<PackageFile> { a, b ->
    val first = a.path.encodeToByteArray()
    val second = b.path.encodeToByteArray()
    for (i in 0 until minOf(first.size, second.size)) {
        val difference = (first[i].toInt() and 0xff) - (second[i].toInt() and 0xff)
        if (difference != 0) return@Comparator difference
    }
    first.size - second.size
}

/**
 * Turns a line of `.snarkignore` into a test of a relative path.
 *
 * `*` matches within a name, `**` matches across directories, `?` matches one character. A pattern without `/`
 * matches a name in any directory; a pattern with `/` inside or at the start is taken from the package root.
 * A pattern that ends with `/` excludes a directory with its content.
 */
private fun ignorePattern(line: String): Regex {
    val directory = line.endsWith("/")
    val pattern = line.removePrefix("/").removeSuffix("/")
    val body = buildString {
        var i = 0
        while (i < pattern.length) {
            when (val char = pattern[i]) {
                '*' -> if (pattern.getOrNull(i + 1) == '*') {
                    append(".*")
                    i++
                } else {
                    append("[^/]*")
                }

                '?' -> append("[^/]")
                else -> append(Regex.escape(char.toString()))
            }
            i++
        }
    }
    val anywhere = !line.startsWith("/") && '/' !in pattern
    return Regex((if (anywhere) "(?:.*/)?" else "") + body + (if (directory) "/.*" else "(?:/.*)?"))
}

/**
 * Lists the files of the package directory [root] that make up a package version, sorted by path.
 *
 * The directories `.git`, `.snark` and `build` and the files matched by the patterns of `.snarkignore` (one simple
 * glob pattern per line, `#` starts a comment) are left out. Line endings of files are not normalized.
 */
public fun listPackageFiles(root: Path): List<PackageFile> {
    val ignoreFile = root.resolve(SNARK_IGNORE_FILE)
    val userPatterns = if (ignoreFile.exists()) {
        ignoreFile.readLines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }
    } else {
        emptyList()
    }
    val ignored = (defaultIgnorePatterns + userPatterns).map(::ignorePattern)

    return Files.walk(root).use { paths ->
        paths.filter { it.isRegularFile() }.toList()
    }.mapNotNull { file ->
        // the separator and the Unicode form of names depend on the file system, the listed path does not
        val path = Normalizer.normalize(root.relativize(file).joinToString("/"), Normalizer.Form.NFC)
        if (ignored.any { it.matches(path) }) return@mapNotNull null
        val digest = sha256()
        file.inputStream().use { input ->
            val buffer = ByteArray(1 shl 16)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        PackageFile(path, digest.digest().toHex(), file.fileSize())
    }.sortedWith(utf8Order)
}

/**
 * The canonical file list of a package version: one line `<sha256>  <path>` per file, ordered by the UTF-8 bytes of
 * the path. It has the format of `sha256sum`, so a saved list is verified with `sha256sum -c`.
 */
public fun canonicalFileList(files: Collection<PackageFile>): String =
    files.sortedWith(utf8Order).joinToString("") { "${it.sha256}  ${it.path}\n" }

/**
 * The hash of a package version: `sha256:` and the SHA-256 of the [canonicalFileList]. It does not depend on the
 * order of [files].
 */
public fun versionHash(files: Collection<PackageFile>): String =
    "sha256:" + sha256().digest(canonicalFileList(files).encodeToByteArray()).toHex()
