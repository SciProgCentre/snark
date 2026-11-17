package space.kscience.snark.plugin

import org.gradle.api.GradleException
import org.gradle.api.Project
import org.gradle.testfixtures.ProjectBuilder
import org.junit.jupiter.api.io.TempDir
import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

// LLM generated code: the tasks of the plugin (R0-11 T5: the package server; R0-10 T7: check and build)
class SnarkGradlePluginTest {

    /** Runs the actions of the task [name], as Gradle does. */
    private fun Project.run(name: String) = tasks.getByName(name).let { task -> task.actions.forEach { it.execute(task) } }

    @Test
    fun thePackageServerTaskServesTheDataDirectoryOverStdioByDefault() {
        val project = ProjectBuilder.builder().build()
        project.pluginManager.apply("org.jetbrains.kotlin.jvm")
        project.pluginManager.apply(SnarkGradlePlugin::class.java)

        assertEquals("snark", project.tasks.getByName("snarkPackageMcp").group)
        val snark = project.extensions.getByType(SnarkExtension::class.java)
        assertEquals(project.rootDir.resolve("data"), snark.packageDirectory)
        assertNull(snark.packageMcpPort)
        snark.dataDirectory = project.file("articles/one")
        assertEquals(project.file("articles/one"), snark.packageDirectory)
    }

    @Test
    fun anArticleRepositoryIsCheckedAndBuilt(@TempDir directory: File) {
        // an article repository: the package and its journal profile, no other plugin
        File("../benchmarks/packages/04-reference").copyRecursively(directory.resolve("article"))
        File("../benchmarks/profile").copyRecursively(directory.resolve("profile"))
        val project = ProjectBuilder.builder().withProjectDir(directory).build()
        project.pluginManager.apply(SnarkGradlePlugin::class.java)
        val snark = project.extensions.getByType(SnarkExtension::class.java).apply {
            packageDirectory = directory.resolve("article")
            profileDirectory = directory.resolve("profile")
        }

        // the reference to an unknown label is an error of the check: the task fails, and writes the reports
        val failure = assertFailsWith<GradleException> { project.run("snarkCheck") }
        assertContains(failure.message!!, "has 1 errors")
        val reports = directory.resolve("article/build/snark")
        assertTrue(reports.resolve("check-report.json").isFile && reports.resolve("check-report.html").isFile)
        snark.failOnErrors = false
        project.run("snarkCheck")

        snark.buildFormats = listOf("html", "jats")
        snark.buildStrict = false
        project.run("snarkBuild")
        assertTrue(reports.resolve("html/index.html").isFile && reports.resolve("article.xml").isFile)
        assertTrue(reports.resolve("build-manifest.json").isFile)

        // both tasks wrote their calls to the event log of the package
        val events = directory.resolve("article/.snark/events.jsonl").readLines()
        assertEquals(3, events.size)
        assertTrue(events.all { "\"actor\":\"gradle\"" in it })

        snark.buildFormats = listOf("docx")
        assertContains(assertFailsWith<GradleException> { project.run("snarkBuild") }.message!!, "Unknown format 'docx'")
    }
}
