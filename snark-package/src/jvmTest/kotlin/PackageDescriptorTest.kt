package space.kscience.snark.pkg

import kotlinx.io.Buffer
import kotlinx.io.writeString
import space.kscience.dataforge.io.yaml.YamlMetaFormat
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.html.document.DocumentDescriptor
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PackageDescriptorTest {

    private fun readMeta(yaml: String): Meta = YamlMetaFormat.readMeta(Buffer().apply { writeString(yaml) })

    @Test
    fun fullManifest() {
        val descriptor = PackageDescriptor.read(
            readMeta(
                """
                id: snark-2026-0001
                version: 2
                license: CC-BY-4.0
                profile: snark-journal-se
                language: ru
                type: research-article
                title: { ru: "Заголовок", en: "Title" }
                abstract: "One language"
                keywords: { ru: ["дерево", "метаданные"], en: ["tree"] }
                contributors:
                  - name: { ru: "Иванов И. И.", en: "Ivanov I. I." }
                    orcid: "0000-0000-0000-0000"
                    email: author@example.org
                    corresponding: true
                    roles: [conceptualization, software]
                    affiliations:
                      - name: { ru: "Центр", en: "Centre" }
                        ror: "https://ror.org/000000000"
                    spin: "1234-5678"
                  - name: Petrov P.
                authors:
                  - name: Ignored
                artifacts:
                  - kind: code
                    ref: "https://example.org/repo/tree/0123abc"
                    license: Apache-2.0
                  - kind: data
                    ref: "doi:10.5281/zenodo.0000000"
                declarations:
                  ai: { used: true, statement: "Used for proofreading" }
                  funding: None
                bibliography: references.bib
                previous: { hash: "sha256:abc", reason: "Revision" }
                agentAvailability: { server: none }
                fragments:
                  - { type: data, name: summary }
                """.trimIndent()
            )
        )

        assertEquals("snark-2026-0001", descriptor.id)
        assertEquals(2, descriptor.version)
        assertEquals(
            listOf("CC-BY-4.0", "snark-journal-se", "ru", "research-article"),
            listOf(descriptor.license, descriptor.profile, descriptor.language, descriptor.type)
        )
        assertEquals("Title", descriptor.title?.get("en"))
        assertEquals("Заголовок", descriptor.title?.get("ru"))
        // a plain string is the value for any language
        assertEquals("One language", descriptor.abstract?.get("en"))
        assertEquals(listOf("дерево", "метаданные"), descriptor.keywords?.get("ru"))
        assertNull(descriptor.plainSummary)

        val (first, second) = descriptor.contributors
        assertEquals("Ivanov I. I.", first.name["en"])
        assertEquals("0000-0000-0000-0000", first.orcid)
        assertTrue(first.corresponding)
        assertEquals(listOf("conceptualization", "software"), first.roles)
        assertEquals("Centre", first.affiliations.single().name?.get("en"))
        assertEquals("https://ror.org/000000000", first.affiliations.single().ror)
        assertEquals("1234-5678", first.spin)
        // a missing ORCID and missing optional fields are not errors
        assertEquals("Petrov P.", second.name.resolve())
        assertNull(second.orcid)
        assertFalse(second.corresponding)
        assertTrue(second.roles.isEmpty() && second.affiliations.isEmpty())
        assertTrue(descriptor.hasAuthorsAndContributors)

        assertEquals(listOf("code", "data"), descriptor.artifacts.map { it.kind })
        assertEquals("doi:10.5281/zenodo.0000000", descriptor.artifacts[1].ref)
        assertEquals("Used for proofreading", descriptor.declarations?.get("ai.statement").string)
        assertEquals("references.bib", descriptor.bibliography)
        assertEquals("sha256:abc", descriptor.previous?.get("hash").string)
    }

    @Test
    fun oldStyleManifest() {
        // the article of the example: a document descriptor without package fields
        val meta = readMeta(Path.of("../examples/document/data/article/document.yaml").readText())
        val descriptor = PackageDescriptor.read(meta)

        assertTrue(descriptor.title!!.resolve()!!.startsWith("SNARK"))
        assertEquals(1, descriptor.version)
        assertEquals(listOf("Serhii Terentiev"), descriptor.contributors.map { it.name.resolve() })
        assertTrue(descriptor.artifacts.isEmpty())
        assertNull(descriptor.license)
        assertFailsWith<IllegalStateException> { descriptor.id }
        // the same metadata is still a valid document descriptor
        assertEquals("article", DocumentDescriptor.read(meta).route)

        // the single affiliation string of the old form is read as an affiliation
        val old = PackageDescriptor.read(readMeta("authors:\n  - name: A. Author\n    affiliation: SPC\n"))
        assertEquals("SPC", old.contributors.single().affiliations.single().name?.resolve())
    }
}
