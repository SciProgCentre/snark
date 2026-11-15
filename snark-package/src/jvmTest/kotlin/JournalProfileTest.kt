package space.kscience.snark.pkg

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.Global
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.Data
import space.kscience.dataforge.data.DataTree
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.getIndexed
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.meta.stringList
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.asName
import space.kscience.dataforge.names.parseAsName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.DocumentBuilder
import space.kscience.snark.html.document.DocumentFragment
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.FtlDocumentProcessor
import space.kscience.snark.html.document.renderDocument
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
    fun profileIsFoundInFourSteps(@TempDir directory: Path) {
        fun Path.profile(id: String, marker: String): Path =
            resolve(id).apply { file("profile.yaml", "id: $id\nversion: 1\nmarker: $marker\n") }

        val pkg = directory.resolve("work/articles/package").createDirectories()
        val home = directory.resolve("home/.snark/profiles")
        fun find(id: String?, explicit: Path? = null) = JournalProfile.find(id, pkg, explicit, home)
        fun marker(id: String?, explicit: Path? = null) = find(id, explicit).also { assertNull(it.warning) }
            .profile.meta["marker"].string

        // step 4: nothing is found, the default profile with a warning that names the identifier
        find("journal").let {
            assertEquals(JournalProfile.DEFAULT, it.profile)
            assertEquals(JournalProfile.NOT_FOUND_CODE, it.warning?.code)
            assertContains(it.warning!!.message, "'journal'")
        }
        // a package without a profile and an identifier that is not a directory name
        assertEquals(JournalProfile.DEFAULT, find(null).also { assertNull(it.warning) }.profile)
        directory.resolve("work").profile("escaped", "outside")
        assertEquals(JournalProfile.DEFAULT, find("../../escaped").profile)

        // step 3: the user directory
        home.profile("journal", "home")
        assertEquals("home", marker("journal"))
        // step 2: `profiles/<id>` above the package, then the nearest one
        directory.resolve("work/profiles").profile("journal", "above")
        assertEquals("above", marker("journal"))
        pkg.resolve("profiles").profile("journal", "near")
        assertEquals("near", marker("journal"))
        // step 1: an explicit directory wins, whatever its name and the identifier asked for
        assertEquals("explicit", marker("journal", directory.resolve("old").profile("journal-v1", "explicit")))

        // a directory that is found but is not a profile is an error, not a reason to look further
        pkg.resolve("profiles/broken").createDirectories()
        assertFailsWith<ProfileReadException> { find("broken") }
    }

    @Test
    fun profileChangesCaptionsOfTheSamePackage(@TempDir directory: Path) {
        fun profile(id: String, numbering: String) =
            JournalProfile.read(directory.resolve(id).apply { file("profile.yaml", "id: $id\nversion: 1\n$numbering") })

        val long = profile(
            "long",
            "numbering:\n  counters:\n    figure: { prefix: { ru: \"Рисунок\", en: \"Figure\" } }\n    equation: { format: \"({n})\" }\n"
        )
        val short = profile("short", "numbering: { counters: { figure: { prefix: { ru: \"Рис.\", en: \"Fig.\" } } } }\n")
        val root = directory.resolve("package").apply {
            file("document.yaml", "id: test-2026-0001\nlanguage: ru\nfragments:\n  - { type: data, name: body }\n")
            file(
                "body.md",
                "\${caption(\"figure\", \"fig-a\")}|\${caption(\"equation\")}|\${label(\"figure\")}|\${ref(\"fig-a\")}"
            )
        }
        val context = Context { plugin(SnarkHtml) }
        val pkg = context.request(SnarkHtml).readPackage(root)

        /** Visible texts of the caption, the equation caption, the label and the reference. */
        fun texts(profile: JournalProfile): List<String> = runBlocking {
            ExportPageContext(context, Name.EMPTY)
                .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(profile))
        }.also { assertEquals("1", it.labels["fig-a"]?.number) }.body.select("a").map { it.wholeText() }

        // the profile changes the captions; a label and a reference stay bare numbers
        assertEquals(listOf("Рисунок${Typography.nbsp}1", "(1)", "2", "1"), texts(long))
        assertEquals(listOf("Рис.${Typography.nbsp}1", "1", "2", "1"), texts(short))
        assertEquals(listOf("1", "1", "2", "1"), texts(JournalProfile.DEFAULT))
    }

    @Test
    fun exampleProfileAndItsTemplateAreConsistent() {
        val context = Context { plugin(SnarkHtml) }
        // the package template of the example profile; the profile is found from it by its identifier
        val pkg = context.request(SnarkHtml).readPackage(Path.of("../examples/profiles/snark-journal-se/template"))
        val lookup = pkg.findProfile(userProfiles = null)
        assertNull(lookup.warning)
        val profile = lookup.profile

        assertEquals("snark-journal-se", profile.id)
        // every file the profile names exists
        val named = listOf("citation.style", "theme.print").map { profile.meta[it].string!! } +
                profile.meta["theme.stylesheets"].stringList!!
        named.forEach { assertTrue(profile.resource(it) != null, "No profile file $it") }
        assertEquals("Рисунок", profile.counter("figure").prefix?.get("ru"))

        // the template fills in everything the journal requires and renders without problems
        val meta = pkg.effectiveMeta(profile)
        assertEquals(emptyList(), profile.requiredPaths.filter { meta.getIndexed(it).isEmpty() })
        val resolved = runBlocking {
            ExportPageContext(context, Name.EMPTY)
                .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(profile, strict = true))
        }
        assertEquals(emptyList(), resolved.diagnostics)
        assertContains(resolved.bodyHtml, "Определение${Typography.nbsp}1")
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
