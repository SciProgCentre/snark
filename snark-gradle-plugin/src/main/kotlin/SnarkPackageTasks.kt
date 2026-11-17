package space.kscience.snark.plugin

import kotlinx.coroutines.runBlocking
import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.api.logging.Logger
import space.kscience.dataforge.context.request
import space.kscience.snark.agents.BUILD_SCOPE
import space.kscience.snark.agents.BuildFormat
import space.kscience.snark.agents.BuildInput
import space.kscience.snark.agents.BuildResult
import space.kscience.snark.agents.CHECK_SCOPE
import space.kscience.snark.agents.CheckInput
import space.kscience.snark.agents.SnarkAgents
import space.kscience.snark.agents.SnarkCommands
import space.kscience.snark.agents.serialName
import space.kscience.snark.agents.snarkContext
import space.kscience.snark.check.CheckReportData
import space.kscience.snark.check.toHtml
import space.kscience.snark.check.toJson
import space.kscience.snark.check.toReport
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

// LLM generated code: the Gradle tasks snarkCheck and snarkBuild (R0-10 T7)

/** Codes that mean a required external tool is missing, as for `snark build`. */
private val TOOL_MISSING_CODES = setOf("pdf.engine.missing")

private fun Logger.diagnostic(severity: String, line: String) = when (severity) {
    "error" -> error(line)
    "warning" -> warn(line)
    else -> info(line)
}

/**
 * Registers `snarkCheck` and `snarkBuild` for the package of `snark.packageDirectory`. They run the operations
 * `package.check` and `package.build` of the catalog, as `snark check` and `snark build` do, and write the same event
 * log. They are registered whatever other plugins the project has: an article repository needs only these.
 */
internal fun Project.registerPackageTasks(snark: SnarkExtension) {
    tasks.register("snarkCheck") {
        group = "snark"
        description = "Checks the article package for its journal and writes check-report.json and check-report.html"
        outputs.upToDateWhen { false }
        doLast {
            val context = snarkContext()
            try {
                val session = SnarkCommands.open(
                    context, snark.packageDirectory.toPath(), snark.profileDirectory?.toPath(), setOf(CHECK_SCOPE),
                    actor = "gradle", warn = logger::warn,
                )
                val data = runBlocking {
                    context.request(SnarkAgents).runner().call(
                        "package.check", session, CheckInput(offline = snark.checkOffline),
                        CheckInput.serializer(), CheckReportData.serializer(),
                    )
                }
                val directory = (snark.reportDirectory?.toPath() ?: session.buildDirectory).createDirectories()
                val report = data.toReport()
                directory.resolve("check-report.json").writeText(report.toJson())
                directory.resolve("check-report.html").writeText(report.toHtml())
                data.results.forEach { r ->
                    logger.diagnostic(r.severity, "${r.severity} ${r.code}${r.location?.let { " (${it.fragment})" } ?: ""}: ${r.message}")
                }
                val errors = data.summary["error"] ?: 0
                logger.lifecycle(
                    "Checked ${data.packageId}: $errors errors, ${data.summary["warning"] ?: 0} warnings; level ${data.level}. " +
                            "Report: ${directory.resolve("check-report.html")}"
                )
                if (errors > 0 && snark.failOnErrors) throw GradleException("The package ${data.packageId} has $errors errors.")
            } finally {
                context.close()
            }
        }
    }

    tasks.register("snarkBuild") {
        group = "snark"
        description = "Builds the article package: HTML, PDF and JATS with MANIFEST.sha256 and build-manifest.json"
        outputs.upToDateWhen { false }
        doLast {
            val formats = snark.buildFormats.map { name ->
                BuildFormat.entries.firstOrNull { it.serialName == name }
                    ?: throw GradleException("Unknown format '$name' in snark.buildFormats; the formats are html, pdf, jats.")
            }
            val context = snarkContext()
            try {
                var session = SnarkCommands.open(
                    context, snark.packageDirectory.toPath(), snark.profileDirectory?.toPath(), setOf(BUILD_SCOPE),
                    actor = "gradle", warn = logger::warn,
                )
                snark.buildDirectory?.let { session = session.withBuildDirectory(it.toPath().toAbsolutePath()) }
                val result = runBlocking {
                    context.request(SnarkAgents).runner().call(
                        "package.build", session, BuildInput(formats.distinct(), snark.buildStrict),
                        BuildInput.serializer(), BuildResult.serializer(),
                    )
                }
                result.diagnostics.forEach { d ->
                    logger.diagnostic(d.severity, "${d.severity} ${d.code}${d.fragment?.let { " ($it)" } ?: ""}: ${d.message}")
                }
                val counts = result.manifest.diagnostics
                logger.lifecycle(
                    "Built ${result.manifest.outputs.size} files into ${result.directory}: " +
                            "${counts["ERROR"] ?: 0} errors, ${counts["WARNING"] ?: 0} warnings."
                )
                result.diagnostics.firstOrNull { it.code in TOOL_MISSING_CODES }?.let {
                    throw GradleException("A required tool is missing: ${it.message}")
                }
                if (result.errors && snark.failOnErrors) throw GradleException("The package has ${counts["ERROR"]} errors.")
            } finally {
                context.close()
            }
        }
    }
}
