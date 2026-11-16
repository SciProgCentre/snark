package space.kscience.snark.math

import space.kscience.dataforge.context.AbstractPlugin
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.PluginFactory
import space.kscience.dataforge.context.PluginTag
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.boolean
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.document.DocumentPass
import space.kscience.snark.html.document.ResolvedDocument
import java.nio.file.Path

/**
 * Formulas and diagrams drawn at build time: adds a [MathPass] with [PandocMathRenderer] and a [DiagramPass] with
 * [MmdcDiagramRenderer] to the documents of the context.
 *
 * The passes take the rest from the metadata of each document: the package directory (`packageRoot`) for the
 * formula cache and the diagram files, and the Mermaid theme of the journal profile (`theme.mermaid`, relative to
 * `profileRoot`).
 *
 * Plugin metadata:
 * - `pandoc` — the Pandoc executable or its directory, `./pandoc` by default;
 * - `mmdc` — the `mmdc` executable, found on the `PATH` by default; without it only committed diagram files are used;
 * - `puppeteerConfig` — Puppeteer launch options for `mmdc`;
 * - `strict` — formulas that can't be rendered and missing diagrams are errors;
 * - `render` — `false` to only read diagram files, as a check does.
 */
// LLM generated code: the SnarkMath plugin of R0-05 T6
public class SnarkMath(meta: Meta = Meta.EMPTY) : AbstractPlugin(meta) {
    override val tag: PluginTag get() = Companion.tag

    private val strict = meta["strict"].boolean ?: false

    private val mathRenderer: MathRenderer by lazy {
        meta["pandoc"].string?.let { PandocMathRenderer(Path.of(it).toAbsolutePath()) } ?: PandocMathRenderer()
    }

    // looked for once, when the first document has diagrams
    private val mmdc: Path? by lazy { meta["mmdc"].string?.let { Path.of(it) } ?: MmdcDiagramRenderer.findOnPath() }

    private val puppeteerConfig: Path? = meta["puppeteerConfig"].string?.let { Path.of(it) }

    private fun packageRoot(document: ResolvedDocument): Path? =
        document.meta[DiagramPass.PACKAGE_ROOT_KEY].string?.let { Path.of(it) }

    /** `theme.mermaid` of the profile, resolved against the profile directory. */
    private fun theme(document: ResolvedDocument): Path? {
        val theme = document.meta[THEME_KEY].string ?: return null
        return document.meta[PROFILE_ROOT_KEY].string?.let { Path.of(it).resolve(theme) } ?: Path.of(theme)
    }

    private val passes: Map<Name, DocumentPass> by lazy {
        mapOf(
            "math".asName() to MathPass(mathRenderer, { packageRoot(it)?.let(MathCache::of) }, strict),
            "diagram".asName() to DiagramPass(
                renderersOf = { document ->
                    listOfNotNull(mmdc?.let { MmdcDiagramRenderer(it, theme(document), puppeteerConfigFile = puppeteerConfig) })
                },
                render = meta["render"].boolean ?: true,
                strict = strict,
            ),
        )
    }

    override fun content(target: String): Map<Name, Any> = when (target) {
        DocumentPass.DF_TYPE -> passes
        else -> super.content(target)
    }

    public companion object : PluginFactory<SnarkMath> {
        override val tag: PluginTag = PluginTag("snark.math")
        override fun build(context: Context, meta: Meta): SnarkMath = SnarkMath(meta)

        /** The Mermaid configuration file in a journal profile. */
        public const val THEME_KEY: String = "theme.mermaid"

        /** The profile directory in the document metadata, as a journal profile puts it. */
        public const val PROFILE_ROOT_KEY: String = "profileRoot"
    }
}
