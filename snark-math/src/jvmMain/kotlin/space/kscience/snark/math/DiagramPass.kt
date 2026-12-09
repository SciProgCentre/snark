package space.kscience.snark.math

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.await
import space.kscience.dataforge.io.Binary
import space.kscience.dataforge.io.asBinary
import space.kscience.dataforge.io.toByteArray
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentPass
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import kotlin.io.path.createDirectories
import kotlin.io.path.isDirectory
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Replaces diagram sources of a rendered document with SVG files kept in the package, `figures/generated/<key>.svg`,
 * where the key is [DiagramRenderer.key] of the source.
 *
 * A diagram is a Markdown code block `pre > code.language-mermaid` or a raw HTML block `pre.mermaid`. A file is
 * looked for among the files of the document and in the package directory, named by `packageRoot` in the document
 * metadata. If there is none, the renderer of the language draws it and the file is written into the package, so
 * the author commits it and a build without the renderer finds it. A diagram without a file stays as it is and is
 * reported as `diagram.missing`.
 *
 * The block becomes `figure.snark-diagram` with the image and the source in `details.snark-diagram-source`; a script
 * of a page may draw an interactive diagram from that source. The file is added to the files of the document.
 * Files of `figures/generated/` that no diagram uses are reported as `diagram.orphan`.
 *
 * @param renderersOf renderers of a document by [DiagramRenderer.language], for example with the theme of its
 * journal profile; with none, only existing files are used
 * @param render draw missing diagrams and write their files; a check only reads them
 * @param strict a missing diagram is an error instead of a warning
 */
// LLM generated code: the diagram pass of R0-05 T5 with SVG files kept in the package
public class DiagramPass(
    private val renderersOf: (ResolvedDocument) -> List<DiagramRenderer>,
    private val render: Boolean = true,
    private val strict: Boolean = false,
    override val order: Int = ORDER,
) : DocumentPass {

    /** A pass with the same [renderers] for every document. */
    public constructor(
        renderers: List<DiagramRenderer> = emptyList(),
        render: Boolean = true,
        strict: Boolean = false,
        order: Int = ORDER,
    ) : this({ renderers }, render, strict, order)

    private class Diagram(val block: Element, val language: String, val source: String, val fragment: String?)

    override suspend fun apply(document: ResolvedDocument): ResolvedDocument {
        val body = Jsoup.parseBodyFragment(document.bodyHtml)
        body.outputSettings().prettyPrint(false)
        val packageRoot = document.meta[PACKAGE_ROOT_KEY].string?.let { Path.of(it) }
        val renderers = renderersOf(document)
        val languages = renderers.map { it.language }.toSet() + MERMAID

        // diagrams in document order, each with the fragment of the nearest labelled element before it
        val diagrams = mutableListOf<Diagram>()
        var fragment: String? = null
        body.body().allElements.forEach { element ->
            document.labels[element.id()]?.let { fragment = it.fragment }
            diagram(element, languages, fragment)?.let { diagrams += it }
        }

        val assets = document.assets.toSortedMap()
        val diagnostics = mutableListOf<Diagnostic>()
        val used = mutableSetOf<String>()
        diagrams.forEach { diagram ->
            val key = DiagramRenderer.key(diagram.source)
            val path = "$DIRECTORY/$key.svg"
            val location = diagram.fragment?.let { Location(it) }
            val svg = assets[path]?.await()?.toByteArray()?.decodeToString()
                ?: packageRoot?.resolve(path)?.takeIf { it.isRegularFile() }?.readText()
                ?: draw(diagram, renderers, packageRoot, path, location, diagnostics)
                ?: return@forEach
            assets[path] = Data.wrapValue<Binary>(svg.encodeToByteArray().asBinary())
            used += path
            replace(diagram, path)
        }

        // files that no diagram uses, among the files of the document and in the package directory
        val generated = assets.keys.filter { it.startsWith("$DIRECTORY/") } +
            (packageRoot?.resolve(DIRECTORY)?.takeIf { it.isDirectory() }?.listDirectoryEntries("*.svg")
                ?.map { "$DIRECTORY/${it.name}" } ?: emptyList())
        generated.toSortedSet().minus(used).forEach { path ->
            diagnostics += Diagnostic(
                code = "diagram.orphan",
                severity = Severity.INFO,
                message = "The file '$path' is not used by any diagram of the document.",
                location = null,
                hint = "Delete the file if the diagram was changed or removed.",
            )
        }

        if (diagrams.isEmpty() && diagnostics.isEmpty()) return document
        return document.copy(
            bodyHtml = body.body().html(),
            assets = assets,
            diagnostics = document.diagnostics + diagnostics,
        )
    }

    /** The diagram of a code block or a raw `pre.<language>` block, or `null` for other elements. */
    private fun diagram(element: Element, languages: Set<String>, fragment: String?): Diagram? =
        diagramSource(element, languages)?.let { (language, source) -> Diagram(element, language, source, fragment) }

    /** Draws a missing diagram and writes its file into the package; `null` with a diagnostic if it can't. */
    private suspend fun draw(
        diagram: Diagram,
        renderers: List<DiagramRenderer>,
        packageRoot: Path?,
        path: String,
        location: Location?,
        diagnostics: MutableList<Diagnostic>,
    ): String? {
        val renderer = renderers.firstOrNull { it.language == diagram.language }
        if (renderer == null || !render || packageRoot == null) {
            diagnostics += Diagnostic(
                code = "diagram.missing",
                severity = if (strict) Severity.ERROR else Severity.WARNING,
                message = "The ${diagram.language} diagram has no file '$path'.",
                location = location,
                hint = "Run `snark build` on a machine with mermaid-cli and commit `$DIRECTORY/`.",
            )
            return null
        }
        return when (val result = renderer.render(diagram.source)) {
            is DiagramResult.Ok -> result.svg.also { write(packageRoot.resolve(path), it) }
            is DiagramResult.Failed -> {
                diagnostics += Diagnostic(
                    code = "diagram.render",
                    severity = if (strict) Severity.ERROR else Severity.WARNING,
                    message = "The ${diagram.language} diagram can't be drawn: ${result.message}.",
                    location = location,
                    hint = "Correct the source of the diagram.",
                )
                null
            }
        }
    }

    private fun write(file: Path, svg: String) {
        file.parent.createDirectories()
        // a concurrent build never sees a half-written file
        val temporary = Files.createTempFile(file.parent, "diagram", ".tmp")
        temporary.writeText(svg)
        Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING)
    }

    /** Replaces the block with the image; the source is kept for readers and scripts. */
    private fun replace(diagram: Diagram, path: String) {
        val block = diagram.block
        val figure = Element("figure").addClass(DIAGRAM_CLASS).attr("data-language", diagram.language)
        if (block.id().isNotEmpty()) figure.id(block.id())
        figure.appendElement("img").attr("src", path).attr("alt", alt(diagram))
        val details = figure.appendElement("details").addClass(SOURCE_CLASS)
        details.appendElement("summary").text(diagram.language)
        details.appendElement("pre").appendElement("code").text(diagram.source)
        block.replaceWith(figure)
    }

    /**
     * `accTitle` of the source, the caption of the enclosing figure or the name of the language. Formulas of the
     * caption give their MathML text, not the TeX of their annotations.
     */
    private fun alt(diagram: Diagram): String =
        ACC_TITLE.find(diagram.source)?.groupValues?.get(1)?.trim()
            ?: diagram.block.parents().firstOrNull { it.normalName() == "figure" }?.selectFirst("figcaption")
                ?.clone()?.apply { select("annotation").remove() }?.text()?.takeIf { it.isNotBlank() }
            ?: "${diagram.language} diagram"

    public companion object {
        /** Diagrams are drawn after math ([order][DocumentPass.order] 200). */
        public const val ORDER: Int = 300

        /** Metadata key with the absolute path of the package directory, where the files are written. */
        public const val PACKAGE_ROOT_KEY: String = "packageRoot"

        /** The directory of diagram files, relative to the package directory. */
        public const val DIRECTORY: String = "figures/generated"

        public const val DIAGRAM_CLASS: String = "snark-diagram"

        public const val SOURCE_CLASS: String = "snark-diagram-source"

        private const val MERMAID = "mermaid"
        private val ACC_TITLE = Regex("""^\s*accTitle\s*:\s*(.+)$""", RegexOption.MULTILINE)

        /**
         * The file of a diagram in a rendered body, `figures/generated/<key>.svg`: of a drawn diagram
         * (`figure.snark-diagram`) or of a Mermaid block that is not drawn yet, which this pass would draw into that
         * file. `null` for other elements.
         */
        public fun diagramFile(element: Element): String? =
            if (element.normalName() == "figure" && element.hasClass(DIAGRAM_CLASS)) {
                element.selectFirst("> img")?.attr("src")?.takeIf { it.startsWith("$DIRECTORY/") }
            } else {
                diagramSource(element, setOf(MERMAID))?.let { (_, source) -> "$DIRECTORY/${DiagramRenderer.key(source)}.svg" }
            }
    }
}

private val BREAK = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)

/**
 * The language and the source of a diagram block: a code block `pre > code.language-<language>` or a raw
 * `pre.<language>` block of one of [languages]; `null` for other elements and for drawn diagrams.
 */
private fun diagramSource(element: Element, languages: Set<String>): Pair<String, String>? {
    if (element.normalName() != "pre" || element.parents().any { it.hasClass(DiagramPass.DIAGRAM_CLASS) }) return null
    val code = element.children().singleOrNull()?.takeIf { it.normalName() == "code" }
    val codeLanguage = code?.classNames()?.firstOrNull { it.startsWith("language-") }?.removePrefix("language-")
    return when {
        code != null && codeLanguage in languages -> codeLanguage!! to code.wholeText().trimEnd()
        else -> element.classNames().firstOrNull { it in languages }?.let { it to rawDiagramSource(element) }
    }
}

/**
 * The source of a raw block as Mermaid reads it in a browser: the HTML of the block with entities decoded and line
 * breaks written as `<br/>`, without the common indentation.
 */
private fun rawDiagramSource(element: Element): String =
    Parser.unescapeEntities(element.html(), false).replace(BREAK, "<br/>").trimIndent().trim()
