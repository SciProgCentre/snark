package space.kscience.snark.check

import org.jsoup.nodes.Element
import space.kscience.snark.pkg.listPackageFiles
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.int
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import java.net.URLDecoder
import java.util.IdentityHashMap
import javax.imageio.ImageIO
import kotlin.io.path.Path

// LLM generated code: the structure checks of R0-07 T3

/**
 * A check that reports the diagnostics of rendering whose codes start with one of [prefixes], with their own
 * severity. A diagnostic without a hint gets [defaultHint].
 */
public abstract class RenderingDiagnosticsCheck(
    override val id: String,
    private val prefixes: List<String>,
    private val defaultHint: String,
    override val group: String = "structure",
) : PackageCheck {
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> =
        context.document.diagnostics.filter { diagnostic -> prefixes.any { diagnostic.code.startsWith(it) } }
            .map { if (it.hint.isNullOrBlank()) it.copy(hint = defaultHint) else it }
}

/** `structure.labels`: problems of labels, references and templates found while the document is rendered. */
public object StructureLabelsCheck : RenderingDiagnosticsCheck(
    "structure.labels", listOf("label.", "ref.", "template."),
    "Correct the template expression in the fragment.",
)

/** `structure.math`: formulas that can't be rendered and diagrams that can't be drawn or are missing. */
public object StructureMathCheck : RenderingDiagnosticsCheck(
    "structure.math", listOf("math.", "diagram."),
    "Correct the formula or the diagram source.",
)

/**
 * The fragment of each element of the document body: the fragment of the nearest labelled element before it, or
 * `null` before the first label. Rendered bodies have no fragment markers, so this is the best known place.
 */
internal fun ResolvedDocument.fragments(): Map<Element, String?> {
    val result = IdentityHashMap<Element, String?>()
    var fragment: String? = null
    body.allElements.forEach { element ->
        labels[element.id()]?.let { fragment = it.fragment }
        result[element] = fragment
    }
    return result
}

/** `structure.unreferenced`: a figure, table or listing that no `${ref()}` of the text refers to. */
public object StructureUnreferencedCheck : PackageCheck {
    override val id: String = "structure.unreferenced"
    override val group: String = "structure"
    override val network: Boolean = false

    private val counters = setOf("figure", "table", "listing")

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val referenced = context.document.references.map { it.key }.toSet()
        return context.document.labels.labels.values
            .filter { it.counter in counters && it.key !in referenced }
            .map { label ->
                Diagnostic(
                    id, Severity.WARNING, "The ${label.counter} '${label.key}' is not referred to in the text.",
                    Location(label.fragment),
                    hint = "Refer to it with \${ref(\"${label.key}\")} where the text discusses it.",
                )
            }
    }
}

/** A link that names a file of the package: its path relative to the package directory, or `null` for others. */
internal fun packagePath(link: String): String? {
    if (link.isBlank() || link.startsWith("#") || link.startsWith("//") || SCHEME.containsMatchIn(link)) return null
    val path = URLDecoder.decode(link.substringBefore('#').substringBefore('?'), Charsets.UTF_8)
    if (path.isEmpty()) return null
    val parts = ArrayDeque<String>()
    for (part in path.trimStart('/').split('/')) when (part) {
        "", "." -> {}
        // a path that leaves the package directory names no file of the package
        ".." -> if (parts.isEmpty()) return ".." else parts.removeLast()
        else -> parts.addLast(part)
    }
    return parts.joinToString("/")
}

private val SCHEME = Regex("""^[A-Za-z][A-Za-z0-9+.-]*:""")

/**
 * `structure.images`: an image of the document is a file of the package (`ERROR` if not) and has a text
 * alternative (`WARNING`). With `minWidth` or `minHeight` in the profile, a raster image smaller than that is
 * reported (`WARNING`). Images from other sites are left to `structure.links.external`.
 */
public object StructureImagesCheck : PackageCheck {
    override val id: String = "structure.images"
    override val group: String = "structure"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> = buildList {
        val files = context.currentFiles()
        val minWidth = config["minWidth"].int
        val minHeight = config["minHeight"].int
        val fragments = context.document.fragments()
        context.document.body.select("img").forEach { image ->
            val src = image.attr("src")
            val location = fragments[image]?.let { Location(it) }
            fun problem(severity: Severity, message: String, hint: String) =
                add(Diagnostic(id, severity, message, location, hint))

            if (image.attr("alt").isBlank()) problem(
                Severity.WARNING, "The image '$src' has no text alternative.",
                "Describe the image in its `alt` attribute.",
            )
            val path = packagePath(src) ?: return@forEach
            if (path !in files) {
                problem(Severity.ERROR, "The image '$src' is not a file of the package.", "Add the file or correct the path.")
                return@forEach
            }
            if (minWidth == null && minHeight == null) return@forEach
            // ImageIO reads PNG, JPEG, GIF and BMP; other formats such as SVG have no pixel size
            val raster = runCatching { ImageIO.read(context.pkg.root.resolve(path).toFile()) }.getOrNull() ?: return@forEach
            if ((minWidth != null && raster.width < minWidth) || (minHeight != null && raster.height < minHeight)) problem(
                Severity.WARNING,
                "The image '$src' is ${raster.width}×${raster.height} pixels, smaller than the journal requires " +
                        "(${minWidth ?: "any"}×${minHeight ?: "any"}).",
                "Use an image of a higher resolution or a vector format.",
            )
        }
    }
}

/** `structure.links.internal`: a relative link of the document leads to a file of the package. */
public object StructureInternalLinksCheck : PackageCheck {
    override val id: String = "structure.links.internal"
    override val group: String = "structure"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val files = context.currentFiles()
        val fragments = context.document.fragments()
        return context.document.body.select("a[href]").mapNotNull { link ->
            val href = link.attr("href")
            val path = packagePath(href) ?: return@mapNotNull null
            // a link to a directory is fine if the directory has files
            if (path in files || files.any { it.startsWith("$path/") }) return@mapNotNull null
            Diagnostic(
                id, Severity.ERROR, "The link '$href' does not lead to a file of the package.",
                fragments[link]?.let { Location(it) },
                hint = "Add the file to the package or correct the link.",
            )
        }
    }
}

/**
 * `names.collision`: two files of the package got the same data name when it was read (`intro.md` and `intro.html`
 * are both `intro`), so only one of them is in the package content (`ERROR`).
 */
public object NamesCollisionCheck : PackageCheck {
    override val id: String = "names.collision"
    override val group: String = "structure"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> =
        context.pkg.nameCollisions.map { collision ->
            val root = context.pkg.root.toAbsolutePath().normalize()
            val files = collision.files.map { file ->
                runCatching { root.relativize(Path(file).toAbsolutePath().normalize()).joinToString("/") }.getOrDefault(file)
            }
            Diagnostic(
                id, Severity.ERROR,
                "The files ${files.joinToString { "'$it'" }} have the same name '${collision.name}'; only '${files.first()}' is read.",
                Location(collision.name.toString()),
                "Rename or remove all but one of the files.",
            )
        }
}

/** The checks of the `structure` group that work without the network. */
public val structureChecks: List<PackageCheck> = listOf(
    StructureLabelsCheck, StructureMathCheck, StructureUnreferencedCheck, StructureImagesCheck, StructureInternalLinksCheck,
    NamesCollisionCheck,
)

/**
 * Paths of the files of the package as they are now: rendering may have added files to the package since it was
 * read (a diagram drawn into `figures/generated/`), and they are files of the package as well.
 */
internal fun CheckContext.currentFiles(): Set<String> =
    pkg.files.map { it.path }.toSet() + listPackageFiles(pkg.root).map { it.path }
