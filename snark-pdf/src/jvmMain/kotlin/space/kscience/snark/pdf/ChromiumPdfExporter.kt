package space.kscience.snark.pdf

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Severity
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path
import kotlin.io.path.deleteIfExists
import kotlin.io.path.isDirectory
import kotlin.io.path.isExecutable
import kotlin.io.path.isRegularFile
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.fileSize

// LLM generated code: the Chromium PDF exporter of R0-08 T3 (decision D1)

/**
 * Prints the print HTML of a request with Chromium headless (Chrome, Chromium or Edge): MathML, CSS page margin
 * boxes, bookmarks from headings and links. It writes the reader PDF only; PDF/A is not available (decision D1).
 *
 * @param executable the browser; `null` finds it with [find]
 * @param timeoutSeconds time for one document
 */
public class ChromiumPdfExporter(
    private val executable: Path? = find(),
    private val timeoutSeconds: Long = 120,
) : PdfExporter {

    /** `chromium-<major version>`, or `chromium` if the version can't be read. */
    override val id: String by lazy { executable?.let { "chromium" + (version(it)?.let { v -> "-$v" } ?: "") } ?: "chromium" }

    override fun supports(variant: PdfVariant): Boolean = variant == PdfVariant.READER

    override suspend fun export(request: PdfRequest, target: Path): List<Diagnostic> = withContext(Dispatchers.IO) {
        if (!supports(request.variant)) return@withContext listOf(
            Diagnostic(
                "pdf.variant", Severity.ERROR, "Chromium can't write the ${request.variant} PDF (PDF/A).", null,
                hint = "Build the reader PDF; PDF/A comes in a later release.",
            )
        )
        val browser = executable ?: return@withContext listOf(missing())
        val work = Files.createTempDirectory("snark-pdf")
        try {
            val page = writePrintHtml(request, work.resolve("print"))
            Files.createDirectories(target.toAbsolutePath().parent)
            target.deleteIfExists()
            val arguments = listOf(
                browser.toString(), "--headless=new", "--disable-gpu", "--no-first-run", "--no-default-browser-check",
                "--no-pdf-header-footer", "--generate-pdf-document-outline",
                "--user-data-dir=${work.resolve("profile").toAbsolutePath()}",
                "--print-to-pdf=${target.toAbsolutePath()}",
                page.toAbsolutePath().toUri().toString(),
            )
            val log = work.resolve("chromium.log")
            val process = ProcessBuilder(arguments).redirectErrorStream(true).redirectOutput(log.toFile()).start()
            val finished = process.waitFor(timeoutSeconds, TimeUnit.SECONDS)
            if (!finished) process.destroyForcibly()
            when {
                !finished -> listOf(failure("Chromium did not finish in $timeoutSeconds s.", log))
                process.exitValue() != 0 -> listOf(failure("Chromium stopped with exit code ${process.exitValue()}.", log))
                !target.isRegularFile() || target.fileSize() == 0L -> listOf(failure("Chromium wrote no PDF.", log))
                // Chromium writes harmless errors of its own on a successful run, so its output is not reported;
                // the metadata and the date come from the manifest
                else -> try {
                    writePdfMetadata(target, request)
                } catch (e: IOException) {
                    listOf(Diagnostic("pdf.metadata", Severity.ERROR, "The metadata of the PDF can't be written: ${e.message}.", null,
                        hint = "Check that the PDF is not open in another program."))
                }
            }
        } catch (e: IOException) {
            listOf(Diagnostic("pdf.engine", Severity.ERROR, "Chromium can't be started: ${e.message}.", null,
                hint = "Check that '$browser' is a working Chrome, Chromium or Edge."))
        } finally {
            work.toFile().deleteRecursively()
        }
    }

    private fun failure(message: String, log: Path): Diagnostic {
        val output = runCatching { log.readText() }.getOrDefault("").lines().filter { it.isNotBlank() }.takeLast(10)
        return Diagnostic(
            "pdf.engine", Severity.ERROR,
            message + if (output.isEmpty()) "" else " Its output: " + output.joinToString(" | "), null,
            hint = "Run the build again; if it keeps failing, check the browser by printing any page to PDF.",
        )
    }

    public companion object {
        /** The environment variable with the path of the browser to print with. */
        public const val ENVIRONMENT_VARIABLE: String = "SNARK_CHROMIUM"

        private val isWindows = File.separatorChar == '\\'

        private val names = listOf("chrome", "chromium", "chromium-browser", "google-chrome", "google-chrome-stable", "msedge", "microsoft-edge")
            .flatMap { if (isWindows) listOf("$it.exe") else listOf(it) }

        /** Usual installation places, in order of preference. */
        private fun installed(): List<Path> = if (isWindows) {
            listOfNotNull(System.getenv("ProgramFiles"), System.getenv("ProgramFiles(x86)"), System.getenv("LOCALAPPDATA"))
                .flatMap { base ->
                    listOf("Google/Chrome/Application/chrome.exe", "Chromium/Application/chrome.exe", "Microsoft/Edge/Application/msedge.exe")
                        .map { Path(base, it) }
                }
        } else listOf(
            "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome",
            "/Applications/Chromium.app/Contents/MacOS/Chromium",
            "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge",
            "/usr/bin/chromium", "/usr/bin/chromium-browser", "/usr/bin/google-chrome", "/usr/bin/microsoft-edge",
        ).map { Path(it) }

        private fun usable(path: Path) = path.isRegularFile() && path.isExecutable()

        /**
         * The browser to print with: the [ENVIRONMENT_VARIABLE], then Chrome, Chromium or Edge on the `PATH`, then
         * the usual installation places; `null` if there is none.
         */
        public fun find(
            environment: Map<String, String> = System.getenv(),
            locations: List<Path> = installed(),
        ): Path? {
            environment[ENVIRONMENT_VARIABLE]?.takeIf { it.isNotBlank() }?.let { return Path(it).takeIf(::usable) }
            val onPath = environment["PATH"].orEmpty().split(File.pathSeparatorChar).filter { it.isNotBlank() }
                .flatMap { directory -> runCatching { names.map { Path(directory.trim('"')).resolve(it) } }.getOrDefault(emptyList()) }
            return (onPath + locations).firstOrNull(::usable)
        }

        /**
         * The major version. On Windows it is the name of the version directory next to the executable (Chrome there
         * opens a window instead of printing `--version`); elsewhere it is read from `--version`.
         */
        internal fun version(executable: Path): String? {
            if (isWindows) return versionDirectory(executable)
            val printed = runCatching {
                val process = ProcessBuilder(executable.toString(), "--version").redirectErrorStream(true).start()
                val text = process.inputStream.bufferedReader().readText()
                if (process.waitFor(30, TimeUnit.SECONDS)) text else null
            }.getOrNull()
            return majorVersion(printed.orEmpty()) ?: versionDirectory(executable)
        }

        /** The highest `157.0.4341.60` directory next to [executable], as its major version. */
        internal fun versionDirectory(executable: Path): String? =
            executable.parent?.takeIf { it.isDirectory() }?.listDirectoryEntries()?.map { it.name }
                ?.filter { VERSION.matches(it) }?.maxByOrNull { name -> name.split('.').fold(0L) { a, p -> a * 100000 + p.toLong() } }
                ?.substringBefore('.')

        private val VERSION = Regex("""\d+\.\d+\.\d+\.\d+""")

        /** The major version in the output of `--version`: `Microsoft Edge 157.0.4341.60` gives `157`. */
        internal fun majorVersion(output: String): String? = Regex("""(\d+)\.\d+\.\d+""").find(output)?.groupValues?.get(1)

        private fun missing() = Diagnostic(
            "pdf.engine.missing", Severity.ERROR, "No Chrome, Chromium or Edge was found to print the PDF.", null,
            hint = "Install Google Chrome, Chromium or Microsoft Edge, or set $ENVIRONMENT_VARIABLE to its executable.",
        )
    }
}
