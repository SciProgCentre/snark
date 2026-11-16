package space.kscience.snark.pkg

import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.getIndexed
import space.kscience.dataforge.meta.string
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
    fun exampleArticleIsAPackage() {
        val pkg = snark.readPackage(Path.of("../examples/document/data/article"))

        assertEquals("snark-2026-0001", pkg.descriptor.id)
        assertEquals(listOf("CC-BY-4.0", "ru"), listOf(pkg.descriptor.license, pkg.descriptor.language))
        assertEquals(listOf("Serhii Terentiev"), pkg.descriptor.contributors.map { it.name.resolve() })
        assertEquals("article", pkg.document.route)
        // the page title is the title in the language of the package
        assertEquals("SNARK: ленивые", pkg.document.title?.substringBefore(" деревья"))
        assertEquals(9, pkg.document.fragments.size)
        // the hash changes with any byte of the article: update it together with the article
        assertEquals("sha256:c8b4762cc6545367f791c82078d4c4800b069132b79ce64a4eba010ac6796dac", pkg.versionHash)
        // the article names its journal; the profile is found above the package, in examples/profiles
        val profile = pkg.findProfile(userProfiles = null).profile
        assertEquals("snark-journal-se", profile.id)
        // the article fills every manifest path that its journal requires; a list of nodes is kept as indexed items
        val meta = pkg.descriptor.meta
        assertEquals(emptyList(), profile.requiredPaths.filter { meta[it] == null && meta.getIndexed(it).isEmpty() })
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
