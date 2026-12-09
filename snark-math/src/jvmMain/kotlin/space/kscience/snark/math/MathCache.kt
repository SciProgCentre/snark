package space.kscience.snark.math

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlin.io.path.createDirectories
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Rendered formulas kept as files `<key>.mml` in [directory].
 *
 * The key is the SHA-256 of the renderer identifier, the display mode and the TeX source, so a new version of
 * a renderer does not reuse old results. The cache only saves time: it does not change the result of a build
 * and is not a part of the version hash of a package.
 *
 * @param onLookup called on every lookup with `true` if the formula was in the cache: the build counts hits and misses
 */
public class MathCache(
    public val directory: Path,
    private val onLookup: (hit: Boolean) -> Unit = {},
) {

    private fun file(rendererId: String, source: MathSource): Path =
        directory.resolve(key(rendererId, source) + EXTENSION)

    /** The cached MathML of [source], or `null` if [rendererId] has not rendered it yet. */
    public operator fun get(rendererId: String, source: MathSource): String? =
        file(rendererId, source).takeIf { it.isRegularFile() }?.readText().also { onLookup(it != null) }

    public operator fun set(rendererId: String, source: MathSource, mathml: String) {
        directory.createDirectories()
        // a concurrent build never sees a half-written file
        val temporary = Files.createTempFile(directory, "math", ".tmp")
        temporary.writeText(mathml)
        Files.move(temporary, file(rendererId, source), StandardCopyOption.REPLACE_EXISTING)
    }

    public companion object {
        /** The cache directory relative to a package directory. */
        public const val DEFAULT_PATH: String = ".snark/cache/math"

        public const val EXTENSION: String = ".mml"

        /** The cache in `.snark/cache/math` of [packageDirectory]. */
        public fun of(packageDirectory: Path, onLookup: (hit: Boolean) -> Unit = {}): MathCache =
            MathCache(packageDirectory.resolve(DEFAULT_PATH), onLookup)

        /** The cache key of [source] rendered by the renderer [rendererId]: 64 hexadecimal digits. */
        public fun key(rendererId: String, source: MathSource): String =
            MessageDigest.getInstance("SHA-256")
                .digest("$rendererId\n${source.display}\n${source.tex}".toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }
    }
}
