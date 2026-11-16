package space.kscience.snark.math

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path
import kotlin.io.path.isExecutable
import kotlin.io.path.isRegularFile
import kotlin.io.path.readText
import kotlin.io.path.writeText

/**
 * Draws Mermaid diagrams with `mmdc` (mermaid-cli), an external tool that needs Node.js and a browser.
 *
 * The SVG is normalized by [normalizeSvg] with the root id `diagram-<key>`, so the same source gives the same file.
 *
 * @param executable the `mmdc` executable
 * @param configFile Mermaid configuration with the theme, `theme/mermaid.json` of a journal profile
 * @param timeoutSeconds time for one diagram; `mmdc` starts a browser for each call
 * @param puppeteerConfigFile Puppeteer launch options for `mmdc`, such as `executablePath` of an installed browser
 * when the browser downloaded by Puppeteer can't run; Puppeteer also reads `PUPPETEER_EXECUTABLE_PATH`
 */
public class MmdcDiagramRenderer(
    private val executable: Path,
    private val configFile: Path? = null,
    private val timeoutSeconds: Long = 120,
    private val puppeteerConfigFile: Path? = null,
) : DiagramRenderer {

    override val language: String = "mermaid"

    /** `mmdc-<version>`; the first use asks `mmdc` for its version. */
    override val id: String by lazy {
        "mmdc-" + run(listOf("--version")).output.lineSequence().first { it.isNotBlank() }.trim()
    }

    override suspend fun render(source: String): DiagramResult = withContext(Dispatchers.IO) {
        val directory = Files.createTempDirectory("snark-diagram")
        try {
            val input = directory.resolve("diagram.mmd").apply { writeText(source) }
            val output = directory.resolve("diagram.svg")
            val rootId = "diagram-" + DiagramRenderer.key(source)
            val arguments = buildList {
                addAll(listOf("--input", input.toString(), "--output", output.toString()))
                addAll(listOf("--svgId", rootId, "--backgroundColor", "transparent", "--quiet"))
                configFile?.let { addAll(listOf("--configFile", it.toAbsolutePath().toString())) }
                puppeteerConfigFile?.let {
                    addAll(listOf("--puppeteerConfigFile", it.toAbsolutePath().toString()))
                }
            }
            val result = run(arguments)
            when {
                result.exitCode != 0 -> DiagramResult.Failed(result.output.trim().ifEmpty { "mmdc failed" })
                !output.isRegularFile() -> DiagramResult.Failed("mmdc wrote no SVG")
                else -> DiagramResult.Ok(normalizeSvg(output.readText(), rootId))
            }
        } catch (e: IOException) {
            DiagramResult.Failed(e.message ?: e.toString())
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    private class Run(val exitCode: Int, val output: String)

    private fun run(arguments: List<String>): Run {
        val log = Files.createTempFile("mmdc", ".log")
        try {
            val process = ProcessBuilder(listOf(executable.toString()) + arguments)
                .redirectErrorStream(true).redirectOutput(log.toFile()).start()
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return Run(-1, "mmdc did not finish in $timeoutSeconds s")
            }
            return Run(process.exitValue(), log.readText())
        } finally {
            Files.deleteIfExists(log)
        }
    }

    public companion object {
        private val names: List<String> =
            if (File.separatorChar == '\\') listOf("mmdc.cmd", "mmdc.exe", "mmdc.bat", "mmdc") else listOf("mmdc")

        /** `mmdc` found in the directories of the `PATH`, or `null`. */
        public fun findOnPath(path: String = System.getenv("PATH").orEmpty()): Path? =
            path.split(File.pathSeparatorChar).filter { it.isNotBlank() }.firstNotNullOfOrNull { directory ->
                // an entry that is not a valid path is skipped
                runCatching { names.map { Path(directory.trim('"')).resolve(it) } }.getOrDefault(emptyList())
                    .firstOrNull { it.isRegularFile() && it.isExecutable() }
            }
    }
}
