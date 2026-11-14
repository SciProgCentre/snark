package space.kscience.snark.pkg

import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.Global
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.asName
import space.kscience.dataforge.names.parseAsName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.DocumentBuilder
import space.kscience.snark.html.document.DocumentFragment
import space.kscience.snark.html.document.FtlDocumentProcessor
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class JournalProfileTest {

    private fun Path.file(path: String, text: String) {
        resolve(path).apply { parent.createDirectories() }.writeText(text)
    }

    private fun Path.profile(): Path = resolve("profile").apply {
        file(
            "profile.yaml",
            """
            id: test-journal
            version: 2
            required: [title.en, license]
            numbering:
              counters:
                figure: { prefix: { ru: "Рисунок", en: "Figure" } }
                equation: { format: "({n})" }
            checks:
              "cite.doi.exists": { severity: warning }
            layer: { a: profile, b: profile, c: profile, d: profile }
            """.trimIndent()
        )
        file("theme/article.css", "body {}")
    }

    @Test
    fun profileIsReadFromDirectory(@TempDir directory: Path) {
        val profile = JournalProfile.read(directory.profile())

        assertEquals("test-journal", profile.id)
        assertEquals(2, profile.version)
        assertEquals(listOf("title.en", "license"), profile.requiredPaths.map { it.toString() })
        assertEquals("warning", profile.checkConfig("cite.doi.exists")["severity"].string)
        assertEquals(profile.root!!.resolve("theme/article.css"), profile.resource("theme/article.css"))
        assertNull(profile.resource("theme/missing.css"))
        // a profile rule over the default rule of the SNARK defaults
        assertEquals("Figure", profile.counter("figure").prefix?.get("en"))
        assertEquals("3", profile.counter("figure").format(3))
        assertEquals("(3)", profile.counter("equation").format(3))
        assertNull(profile.counter("table").prefix)
    }

    @Test
    fun brokenProfileNamesTheFileAndTheField(@TempDir directory: Path) {
        fun failure(manifest: String?): String {
            val root = directory.resolve("broken${manifest.hashCode()}").createDirectories()
            if (manifest != null) root.file("profile.yaml", manifest)
            val message = assertFailsWith<ProfileReadException> { JournalProfile.read(root) }.message!!
            assertContains(message, root.resolve("profile.yaml").toString())
            return message
        }
        failure(null)
        assertContains(failure("version: 1\n"), "`id`")
        assertContains(failure("id: journal\n"), "`version`")
        assertContains(failure("id: journal\nversion: first\n"), "`version`")
        assertContains(failure("id: [a, b\n"), "parsed")
    }

    @Test
    fun layersAreResolvedFromElementToDefaults(@TempDir directory: Path) {
        val profile = JournalProfile.read(directory.profile())
        val root = directory.resolve("package").apply {
            file(
                "document.yaml",
                "id: test-2026-0001\nlayer: { a: package, b: package, c: package }\nfragments:\n  - { type: data, name: text.body }\n"
            )
            file("text/@meta.yaml", "layer: { a: section, b: section }\n")
            file("text/body.md", "---\nlayer: { a: element }\n---\nText")
        }
        val pkg = Context { plugin(SnarkHtml) }.request(SnarkHtml).readPackage(root)

        fun layers(meta: Meta) = listOf("a", "b", "c", "d").map { meta["layer.$it"].string }
        // element over section over package over profile
        assertEquals(
            listOf("element", "section", "package", "profile"),
            layers(pkg.effectiveMeta(profile, "text.body".parseAsName()))
        )
        assertEquals(listOf("package", "package", "package", "profile"), layers(pkg.effectiveMeta(profile)))
        // SNARK defaults are the last layer
        assertEquals("{n}", pkg.effectiveMeta(profile)["numbering.default.format"].string)
    }

    @Test
    fun defaultProfileDescribesTheEngineWithoutAJournal() {
        val profile = JournalProfile.DEFAULT

        assertEquals("snark-default", profile.id)
        assertEquals(1, profile.version)
        assertNull(profile.root)
        assertNull(profile.resource("theme/article.css"))
        assertTrue(profile.requiredPaths.isEmpty())
        assertEquals(Meta.EMPTY, profile.checkConfig("cite.doi.exists"))

        // any counter is counted from 1 and shown as the number alone, without a prefix
        val processor = FtlDocumentProcessor(Global, object : DocumentBuilder {
            override val route: Name = "doc".asName()
            override val documentMeta: Meta = Meta.EMPTY
            override val data: DataTree<*> = DataTree.EMPTY
            override suspend fun fragment(fragment: Data<*>, overrideMeta: Meta?) = Unit
            override suspend fun fragment(fragment: DocumentFragment, overrideMeta: Meta?) = Unit
        })
        listOf("figure", "definition", "anything").forEach { counter ->
            val rule = profile.counter(counter)
            assertNull(rule.prefix)
            // the engine counts from 1; the default rule shows that number as it is
            processor.process("\${label(\"$counter\", \"key-$counter\")}")
            assertEquals(processor.labels.getValue("key-$counter").number, rule.format(1))
        }
    }
}
