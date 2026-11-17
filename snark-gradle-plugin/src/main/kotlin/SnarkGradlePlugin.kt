package space.kscience.snark.plugin

import io.ktor.server.cio.CIO
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.io.asSink
import kotlinx.io.asSource
import kotlinx.io.buffered
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.distribution.DistributionContainer
import org.gradle.kotlin.dsl.findByType
import org.gradle.kotlin.dsl.named
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.workspace.readDirectory
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.agents.packageMcp
import space.kscience.snark.agents.serveStdio
import space.kscience.snark.mcp.mcpStdIo
import space.kscience.snark.mcp.snarkMcp
import java.io.File
import java.time.LocalDateTime

public class SnarkExtension(private val project: Project) {

    private var _dataDirectory: File? = null
    public var dataDirectory: File
        get() = _dataDirectory ?: project.rootDir.resolve(DEFAULT_DATA_PATH)
        set(value) {
            _dataDirectory = value
        }

    public var mcpPort: Int = DEFAULT_MCP_PORT

    private var _packageDirectory: File? = null

    /** The article package that `snarkPackageMcp` serves; [dataDirectory] by default. */
    public var packageDirectory: File
        get() = _packageDirectory ?: dataDirectory
        set(value) {
            _packageDirectory = value
        }

    /** The journal profile directory of the package; by default the one its manifest names is looked up. */
    public var profileDirectory: File? = null

    /** The port of `snarkPackageMcp` over HTTP; null (the default) serves over stdio. */
    public var packageMcpPort: Int? = null

    /** `snarkCheck` does not run the checks that need the network (the default, for reproducible builds). */
    public var checkOffline: Boolean = true

    /** Where `snarkCheck` writes `check-report.json` and `check-report.html`; `build/snark` of the package by default. */
    public var reportDirectory: File? = null

    /** The formats of `snarkBuild`: `html`, `pdf`, `jats`; all by default. */
    public var buildFormats: List<String> = listOf("html", "pdf", "jats")

    /** `snarkBuild` treats a reference to an unknown label as an error (the default). */
    public var buildStrict: Boolean = true

    /** Where `snarkBuild` writes; `build/snark` of the package by default. */
    public var buildDirectory: File? = null

    /** `snarkCheck` and `snarkBuild` fail when the package has errors (the default). */
    public var failOnErrors: Boolean = true

    public companion object {
        public const val DEFAULT_DATA_PATH: String = "data"
        public const val DEFAULT_MCP_PORT: Int = 3000
    }
}

/**
 * A custom Gradle plugin that introduces additional functionality for projects.
 * This plugin automatically applies configuration for specific Gradle plugins and introduces a custom extension `snark`.
 *
 * When applied to a project, this plugin:
 *
 * 1. Creates and adds a custom extension `snark` of type `SnarkExtension` to the project.
 *    The extension can be used to configure properties, such as the default data directory.
 *    Registers the tasks `snarkCheck` and `snarkBuild` of the article package (`snark.packageDirectory`), as
 *    `snark check` and `snark build` do.
 *
 * 2. If the `org.jetbrains.kotlin.jvm` plugin is applied:
 *    - Registers a task named `writeBuildDate` which generates a file containing the current build date and time.
 *    - Configures the `processResources` task to depend on the `writeBuildDate` task, ensuring the build date is written
 *      during the build process.
 *    - Registers task `snarkMcpServer` to run the MCP server.
 *    - Registers task `snarkPackageMcp` to serve the article package (`snark.packageDirectory`) to AI agents: the
 *      tools are the operations of the package catalog, as in `snark mcp`.
 *
 * 3. If the `org.gradle.application` plugin is applied:
 *    - Configures the main application distribution to include the contents of the `dataDirectory` from the `snark` extension
 *      under the `data` subdirectory in the distribution layout.
 *
 * This plugin is designed to streamline the management of build-time metadata and data file distribution for Gradle-based projects.
 */
public class SnarkGradlePlugin : Plugin<Project> {
    override fun apply(target: Project): Unit = with(target) {
        val snarkExtension = SnarkExtension(this)
        extensions.add("snark", snarkExtension)

        // the tasks of an article package: an article repository needs no other plugin
        registerPackageTasks(snarkExtension)

        plugins.withId("org.jetbrains.kotlin.jvm") {
            val writeBuildDate = tasks.register("writeBuildDate") {
                val outputFile = project.layout.buildDirectory.file("resources/main/buildDate")
                doLast {
                    val deployDate = LocalDateTime.now()
                    outputFile.get().asFile.run {
                        parentFile.mkdirs()
                        writeText(deployDate.toString())
                    }
                }
                outputs.file(outputFile)
                outputs.upToDateWhen { false }
            }

            tasks.getByName("processResources").dependsOn(writeBuildDate)

            tasks.register("snarkMcpServer") {
                group = "snark"
                description = "Runs the Snark MCP server"
                doLast {
                    val dataDirectory = snarkExtension.dataDirectory.toPath()
                    logger.info("Reading data for Snark MCP server for data directory: $dataDirectory")
                    val context = Context {
                        plugin(SnarkHtml)
                    }
                    val snark = context.request(SnarkHtml)

                    val data = snark.io.readDirectory(dataDirectory, true, includeExtensions = true)

                    val server = context.embeddedServer(CIO, port = snarkExtension.mcpPort) {
                        snarkMcp(snark, data)
                    }

                    context.launch {
                        val connector = server.application.engine.resolvedConnectors().first()
                        println(
                            "Starting Snark MCP server at http://${connector.host}:${connector.port}"
                        )
                    }
                    val shutdownHook = Thread {
                        server.stop(1000, 2000)
                        context.close()
                    }
                    Runtime.getRuntime().addShutdownHook(shutdownHook)
                    try {
                        server.start(wait = true)
                    } finally {
                        try {
                            Runtime.getRuntime().removeShutdownHook(shutdownHook)
                        } catch (_: IllegalStateException) {
                            // JVM is shutting down
                        }
                        server.stop(1000, 2000)
                        context.close()
                    }
                }
            }

            tasks.register("snarkPackageMcp") {
                group = "snark"
                description = "Serves the article package to AI agents over MCP: stdio, or HTTP with snark.packageMcpPort"
                doLast {
                    servePackageMcp(
                        snarkExtension.packageDirectory.toPath(), snarkExtension.profileDirectory?.toPath(),
                        snarkExtension.packageMcpPort,
                    ) { logger.lifecycle(it) }
                }
            }

            tasks.register("snarkMcpStd") {
                group = "snark"
                description = "Runs the Snark MCP with std io"

                doLast {
                    val dataDirectory = snarkExtension.dataDirectory.toPath()
                    logger.info("Reading data for Snark MCP server for data directory: $dataDirectory")
                    val context = Context {
                        plugin(SnarkHtml)
                    }
                    val snark = context.request(SnarkHtml)

                    val data = snark.io.readDirectory(dataDirectory, true, includeExtensions = true)

                    runBlocking {
                        snark.mcpStdIo(data).join()
                    }
                    context.close()
                }
            }

        }

        plugins.withId("org.gradle.application") {
            extensions.findByType<DistributionContainer>()?.apply {
                named<org.gradle.api.distribution.Distribution>("main") {
                    contents {
                        from(snarkExtension.dataDirectory) {
                            into("data")
                        }
                    }
                }
            }
        }

    }
}
// LLM generated code: the package server of `snarkPackageMcp` (R0-11 T5)

/**
 * Serves the package in [root] as `snark mcp` does: over stdio, or over HTTP at `http://127.0.0.1:<port>/mcp` with
 * a [port]. Messages go to [log]; in stdio mode the standard output that Gradle forwards carries the protocol,
 * so run Gradle with `-q --console=plain`.
 */
internal fun servePackageMcp(root: java.nio.file.Path, profile: java.nio.file.Path?, port: Int?, log: (String) -> Unit) {
    val context = space.kscience.snark.agents.snarkContext()
    val live = space.kscience.snark.agents.packageServer(context, root.toAbsolutePath().normalize(), profile, warn = log)
    val runner = context.request(space.kscience.snark.agents.SnarkAgents).runner()
    try {
        if (port == null) runBlocking {
            log("Serving package ${live.context().pkg.descriptor.id} over stdio.")
            runner.serveStdio(
                System.`in`.asSource().buffered(), System.out.asSink().buffered(), renderContext = context,
            ) { live.context() }
        } else {
            log("Serving package ${live.context().pkg.descriptor.id} at http://127.0.0.1:$port/mcp; stop with Ctrl+C.")
            embeddedServer(CIO, host = "127.0.0.1", port = port) {
                packageMcp(runner, renderContext = context) { live.context() }
            }.start(wait = true)
        }
    } finally {
        context.close()
    }
}
