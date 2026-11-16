package space.kscience.snark.math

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
    private val pandoc: (native: String) -> PandocOutput,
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
        if (sources.isEmpty()) return@withContext emptyList()
        try {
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
        val output = pandoc(nativeDocument(sources))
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

        /**
         * A document in the Pandoc `native` format with a paragraph per formula. Unlike Markdown, it needs no
         * delimiters, so `$` or an empty line inside a formula can't break the batch.
         */
        fun nativeDocument(sources: List<MathSource>): String = sources.joinToString(",\n", "[", "]\n") { source ->
            val type = if (source.display) "DisplayMath" else "InlineMath"
            "Para [Math $type \"${haskellString(source.tex)}\"]"
        }

        fun haskellString(text: String): String = buildString {
            text.forEach { char ->
                when {
                    char == '\\' -> append("\\\\")
                    char == '"' -> append("\\\"")
                    char == '\n' -> append("\\n")
                    char == '\t' -> append("\\t")
                    // `\&` ends a numeric escape, so a digit after it is not read as its part
                    char < ' ' || char == '\u007f' -> append('\\').append(char.code).append("\\&")
                    else -> append(char)
                }
            }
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

        fun runPandoc(pandocPath: Path, native: String): PandocOutput = withTemporaryDirectory { directory ->
            val input = directory.resolve("formulas.native").apply { writeText(native) }
            val output = directory.resolve("formulas.html")
            val log = directory.resolve("pandoc.log")
            try {
                Pandoc.execute(redirectOutput = output, redirectError = log, pandocExecutablePath = pandocPath) {
                    formatFrom("native")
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
