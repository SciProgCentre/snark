package space.kscience.snark.pkg

import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.get
import space.kscience.snark.html.PageFragment
import space.kscience.snark.html.SnarkHtml
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.reflect.typeOf
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ReadPackageTest {

    private val snark = Context { plugin(SnarkHtml) }.request(SnarkHtml)

    @Test
    fun packageIsReadFromDirectory(@TempDir root: Path) {
        root.resolve("document.yaml").writeText(
            """
            id: test-2026-0001
            title: { en: "Title" }
            fragments:
              - { type: data, name: text.body }
            """.trimIndent()
        )
        root.resolve("text").createDirectories().resolve("body.md").writeText("Text")
        root.resolve("build").createDirectories().resolve("out.html").writeText("not a part of the version")

        val pkg = snark.readPackage(root)

        assertEquals(root, pkg.root)
        assertEquals("test-2026-0001", pkg.descriptor.id)
        assertEquals("Title", pkg.descriptor.title?.get("en"))
        // the same manifest as a document
        assertEquals(1, pkg.document.fragments.size)
        assertEquals(typeOf<PageFragment>(), pkg.content["text.body"]?.type)
        assertEquals(listOf("document.yaml", "text/body.md"), pkg.files.map { it.path })
        assertEquals(versionHash(listPackageFiles(root)), pkg.versionHash)
    }

    @Test
    fun missingManifestOrIdIsReportedClearly(@TempDir root: Path) {
        root.resolve("body.md").writeText("Text")
        val noManifest = assertFailsWith<PackageReadException> { snark.readPackage(root) }
        assertContains(noManifest.message!!, "document.yaml")
        assertContains(noManifest.message!!, root.toString())

        root.resolve("document.yaml").writeText("title: No identifier\nfragments:\n  - { type: data, name: body }\n")
        val noId = assertFailsWith<PackageReadException> { snark.readPackage(root) }
        assertContains(noId.message!!, "`id`")
        assertContains(noId.message!!, root.toString())
    }
}
