package space.kscience.snark.math

import space.kscience.dataforge.misc.DfType
import java.security.MessageDigest

/**
 * The result of rendering one diagram.
 */
public sealed interface DiagramResult {
    /** @param svg a standalone SVG file */
    public data class Ok(val svg: String) : DiagramResult

    /** @param message the reason given by the renderer */
    public data class Failed(val message: String) : DiagramResult
}

/**
 * A tool that draws diagrams of one [language] as SVG at build time.
 *
 * A renderer is provided by a context plugin as content of type [DF_TYPE].
 */
@DfType(DiagramRenderer.DF_TYPE)
public interface DiagramRenderer {
    /** Name and version of the tool, for example `mmdc-11.4.2`. */
    public val id: String

    /** The language of the diagram source, as in the class of a code block: `mermaid`. */
    public val language: String

    /** Draws the diagram [source]. The same source gives the same SVG. */
    public suspend fun render(source: String): DiagramResult

    public companion object {
        public const val DF_TYPE: String = "snark.diagramRenderer"

        /** The key of a diagram: the first 16 hexadecimal digits of the SHA-256 of its [source]. */
        public fun key(source: String): String =
            MessageDigest.getInstance("SHA-256").digest(source.toByteArray(Charsets.UTF_8))
                .joinToString("") { "%02x".format(it) }.take(16)
    }
}
