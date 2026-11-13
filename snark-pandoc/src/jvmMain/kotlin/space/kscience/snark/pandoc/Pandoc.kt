package space.kscience.snark.pandoc

import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.Path

public object Pandoc {
    private val logger: Logger = LoggerFactory.getLogger(Pandoc::class.java)

    private fun isOnPath(): Boolean = try {
        ProcessBuilder("pandoc", "--version").start().waitFor()
        true
    } catch (ex: IOException) {
        false
    }

    /**
     * Finds an installed executable: [pandocExecutablePath] itself or a `pandoc`/`pandoc.exe` file inside it
     * when it is the installation directory.
     */
    private fun findInstalled(pandocExecutablePath: Path): Path? = when {
        Files.isRegularFile(pandocExecutablePath) -> pandocExecutablePath
        Files.isDirectory(pandocExecutablePath) -> Files.walk(pandocExecutablePath, 3).use { files ->
            files.filter { Files.isRegularFile(it) && it.fileName.toString().removeSuffix(".exe") == "pandoc" }
                .findFirst().orElse(null)
        }

        else -> null
    }

    /**
     * Checks whether Pandoc can be run without downloading it: it is on the `PATH` or installed
     * at [pandocExecutablePath].
     */
    public fun isAvailable(pandocExecutablePath: Path = Path("./pandoc").toAbsolutePath()): Boolean =
        isOnPath() || findInstalled(pandocExecutablePath) != null

    private fun getOrInstallPandoc(pandocExecutablePath: Path): String = if (isOnPath()) {
        "pandoc"
    } else {
        val installed = findInstalled(pandocExecutablePath) ?: run {
            logger.info("Pandoc not found in the system. Installing it from GitHub")
            PandocInstaller.installPandoc(pandocExecutablePath)
        }
        installed.toAbsolutePath().toString()
    }

    /**
     * Call pandoc with options described by commandBuilder.
     * @param commandBuilder
     * @return true if successfully false otherwise
     */
    public fun execute(
        redirectOutput: Path? = null,
        redirectError: Path? = null,
        pandocExecutablePath: Path = Path("./pandoc").toAbsolutePath(),
        commandBuilder: PandocCommandBuilder.() -> Unit,
    ) {

        val path = getOrInstallPandoc(pandocExecutablePath)

        val commandLine = PandocCommandBuilder().apply(commandBuilder).build(path)
        logger.info("Running pandoc: ${commandLine.joinToString(separator = " ")}")
        val pandoc = ProcessBuilder(commandLine).apply {
            if (redirectOutput != null) {
                redirectOutput(redirectOutput.toFile())
            }
            if (redirectError != null) {
                redirectError(redirectError.toFile())
            }

        }.start()
        pandoc.waitFor()

        if (pandoc.exitValue() != 0)
            error("Non-zero process return for pandoc.")
    }
}
