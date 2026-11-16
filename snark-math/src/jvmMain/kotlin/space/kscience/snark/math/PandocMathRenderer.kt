package space.kscience.snark.math

import io.heapy.kotmark.ext.math.InlineMath
import io.heapy.kotmark.ext.math.MathBlock
import io.heapy.kotmark.ext.math.math
import io.heapy.kotmark.extensions
import io.heapy.kotmark.node.Document
import io.heapy.kotmark.node.Paragraph
import io.heapy.kotmark.renderer.markdown.markdownRenderer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import space.kscience.snark.pandoc.Pandoc
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.readText
import kotlin.io.path.writeText

/** What Pandoc wrote for one call: the HTML and the log with warnings. */
internal class PandocOutput(val html: String, val log: String)

/**
 * A [MathRenderer] that calls Pandoc (`--mathml`) once for a batch of formulas.
 *
 * Pandoc is an external process: it is taken from the `PATH` or from [pandocPath], and downloaded there when it
 * is not found.
 */
public class PandocMathRenderer internal constructor(
    version: () -> String,
    private val pandoc: (markdown: String) -> PandocOutput,
) : MathRenderer {

    /**
     * @param pandocPath the Pandoc executable or its installation directory, used when Pandoc is not on the `PATH`
     */
    public constructor(pandocPath: Path = Path("./pandoc").toAbsolutePath()) : this(
        version = { pandocVersion(pandocPath) },
        pandoc = { runPandoc(pandocPath, it) }
    )

    /** `pandoc-<version>`; the first use asks Pandoc for its version. */
    override val id: String by lazy { "pandoc-" + version() }

    /**
     * One Pandoc call for all [sources]. If the call fails or the number of results is wrong, every formula is
     * rendered by its own call, so that only the formula that breaks the batch fails.
     */
    override suspend fun render(sources: List<MathSource>): List<MathResult> = withContext(Dispatchers.IO) {
        val invalid: Map<MathSource, MathResult> = sources.mapNotNull { source ->
            invalidReason(source)?.let { source to MathResult.Failed(it) }
        }.toMap()
        val valid = sources.filter { it !in invalid }
        val rendered: Map<MathSource, MathResult> = valid.zip(renderValid(valid)).toMap()
        sources.map { invalid[it] ?: rendered.getValue(it) }
    }

    private fun renderValid(sources: List<MathSource>): List<MathResult> {
        if (sources.isEmpty()) return emptyList()
        return try {
            convert(sources)
        } catch (batchFailure: Exception) {
            if (sources.size == 1) {
                listOf(MathResult.Failed(batchFailure.message ?: batchFailure.toString()))
            } else {
                sources.map { source ->
                    try {
                        convert(listOf(source)).single()
                    } catch (failure: Exception) {
                        MathResult.Failed(failure.message ?: failure.toString())
                    }
                }
            }
        }
    }

    private fun convert(sources: List<MathSource>): List<MathResult> {
        val output = pandoc(markdownDocument(sources))
        // one paragraph per formula; `<` inside a formula is escaped, so `</p>` only ends a paragraph
        val paragraphs = output.html.split("</p>").map { it.trim() }.filter { it.isNotEmpty() }
        check(paragraphs.size == sources.size) {
            "Pandoc returned ${paragraphs.size} results for ${sources.size} formulas"
        }
        // a formula that can't be converted stays as TeX in the output and has a warning in the log, in order
        val warnings = output.log.split("[WARNING] ").filter { it.startsWith(CONVERSION_WARNING) }.iterator()
        return paragraphs.map { paragraph ->
            val mathml = mathContent(paragraph)
            when {
                mathml != null -> MathResult.Ok(mathml)
                warnings.hasNext() -> MathResult.Failed(warningMessage(warnings.next()))
                else -> MathResult.Failed("Pandoc could not convert the formula")
            }
        }
    }

    private companion object {
        const val CONVERSION_WARNING = "Could not convert TeX math"

        /** Pandoc reads the batch with the grammar of kotmark: CommonMark with `$…$` and `$$` blocks. */
        const val INPUT_FORMAT = "commonmark+tex_math_dollars"

        val markdownRenderer = markdownRenderer { extensions(extensions { math() }) }

        /**
         * A Markdown document with a paragraph per formula, written by kotmark: inline formulas as `$…$`
         * paragraphs, display formulas as `$$` blocks.
         */
        fun markdownDocument(sources: List<MathSource>): String {
            val document = Document()
            sources.forEach { source ->
                document.appendChild(
                    if (source.display) {
                        MathBlock(source.tex.trimEnd('\n') + "\n")
                    } else {
                        // an inline formula is one line without spaces at its ends
                        Paragraph().apply { appendChild(InlineMath(source.tex.replace('\n', ' ').trim())) }
                    }
                )
            }
            return markdownRenderer.render(document)
        }

        /** Why [source] can't be a part of a batch, or `null`. */
        fun invalidReason(source: MathSource): String? = when {
            source.tex.isBlank() -> "The formula is empty"
            // TeX does not allow a paragraph break in math, and Markdown would split the formula there
            source.display && source.tex.trim('\n').lines().any { it.isBlank() } -> "The formula has an empty line"
            // the CommonMark reader of Pandoc keeps such a formula as text and gives no reason
            !bracesBalanced(source.tex) -> "The formula has unbalanced braces"
            else -> null
        }

        fun bracesBalanced(tex: String): Boolean {
            var depth = 0
            var index = 0
            while (index < tex.length) {
                when (tex[index]) {
                    '\\' -> index++ // `\{` and `\}` are characters, not groups
                    '{' -> depth++
                    '}' -> if (--depth < 0) return false
                }
                index++
            }
            return depth == 0
        }

        /** The presentation MathML inside `<p><math …>…</math>`, without the TeX annotation Pandoc adds. */
        fun mathContent(paragraph: String): String? {
            val math = paragraph.removePrefix("<p>")
            if (!math.startsWith("<math") || !math.endsWith("</math>")) return null
            val content = math.substringAfter('>').removeSuffix("</math>")
            return if (content.startsWith("<semantics>")) {
                content.removePrefix("<semantics>").substringBeforeLast("<annotation ")
            } else {
                content
            }
        }

        /** The reason from a Pandoc warning: the `unexpected …` line with the position, without the long hint. */
        fun warningMessage(warning: String): String {
            val lines = warning.lines()
            val reason = lines.firstOrNull { it.trim().startsWith("unexpected") }?.trim()
                ?: return lines.first().trim()
            val column = lines.firstOrNull { it.trim() == "^" }?.let { it.indexOf('^') - 1 }
            return if (column != null && column > 0) "$reason at position $column" else reason
        }

        fun pandocVersion(pandocPath: Path): String = withTemporaryDirectory { directory ->
            val output = directory.resolve("version.txt")
            Pandoc.execute(redirectOutput = output, pandocExecutablePath = pandocPath) { getVersion() }
            // the first line is `pandoc 3.1.11`
            output.readText().lineSequence().first().trim().substringAfterLast(' ')
        }

        fun runPandoc(pandocPath: Path, markdown: String): PandocOutput = withTemporaryDirectory { directory ->
            val input = directory.resolve("formulas.md").apply { writeText(markdown) }
            val output = directory.resolve("formulas.html")
            val log = directory.resolve("pandoc.log")
            try {
                Pandoc.execute(redirectOutput = output, redirectError = log, pandocExecutablePath = pandocPath) {
                    formatFrom(INPUT_FORMAT)
                    formatTo("html")
                    mathML()
                    wrapStrategy("none")
                    addInputFile(input)
                }
            } catch (failure: IllegalStateException) {
                val details = if (Files.isRegularFile(log)) log.readText().trim() else ""
                error("Pandoc failed" + if (details.isEmpty()) "" else ": $details")
            }
            PandocOutput(output.readText(), log.readText())
        }

        fun <T> withTemporaryDirectory(block: (Path) -> T): T {
            val directory = Files.createTempDirectory("snark-math")
            try {
                return block(directory)
            } finally {
                directory.toFile().deleteRecursively()
            }
        }
    }
}
