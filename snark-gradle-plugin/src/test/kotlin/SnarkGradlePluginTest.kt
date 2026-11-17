package space.kscience.snark.plugin

import org.gradle.testfixtures.ProjectBuilder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// LLM generated code: the task of the package server (R0-11 T5)
class SnarkGradlePluginTest {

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
}
