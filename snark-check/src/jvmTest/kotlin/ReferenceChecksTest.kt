package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir
import space.kscience.snark.html.document.BibliographyEntry
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// LLM generated code: tests of the reference checks without the network (R0-07 T5)
class ReferenceChecksTest {

    private fun entry(key: String, csl: String) =
        BibliographyEntry(key, null, "", Json.parseToJsonElement(csl).jsonObject)

    private val ivanov = """[{"family": "Ivanov", "given": "Ivan"}]"""

    private val bibliography = listOf(
        // the package author by surname and initial
        entry("own1", """{"type": "article-journal", "author": $ivanov, "issued": {"date-parts": [[2020]]},
            "title": "A", "container-title": "J", "DOI": "10.1000/a"}"""),
        // the package author by ORCID
        entry("own2", """{"type": "book", "author": [{"family": "Smith", "given": "Anna",
            "ORCID": "https://orcid.org/0000-0002-1825-0097"}], "issued": {"date-parts": [[2021]]}, "title": "B",
            "publisher": "P"}"""),
        // the same name, but another ORCID: another person
        entry("other3", """{"type": "book", "author": [{"family": "Smith", "given": "Anna", "ORCID": "0000-0001-5109-3700"}],
            "issued": {"date-parts": [[2021]]}, "title": "C", "publisher": "P"}"""),
        entry("other4", """{"type": "article-journal", "author": [{"family": "Petrov", "given": "P"}],
            "issued": {"date-parts": [[2019]]}, "title": "D"}"""),
        // the DOI of own1 in other case
        entry("other5", """{"type": "article-journal", "author": [{"literal": "Sidorov S."}],
            "issued": {"date-parts": [[2018]]}, "title": "E", "container-title": "J", "DOI": "https://doi.org/10.1000/A"}"""),
        entry("other6", """{"type": "article-journal", "editor": [{"family": "Kuznetsov", "given": "K"}],
            "issued": {"date-parts": [[2017]]}, "container-title": "J", "DOI": "10.1/x"}"""),
    )

    private val diagnostics = listOf(
        Diagnostic("cite.unused", Severity.WARNING, "Unused source.", null, hint = "Cite it."),
        Diagnostic("cite.key.unknown", Severity.ERROR, "Unknown key.", Location("intro")),
        // belongs to the structure group
        Diagnostic("ref.unknown", Severity.WARNING, "Unknown label.", null, hint = "Define it."),
    )

    @Test
    fun referenceProblemsAreReported(@TempDir root: Path) = runBlocking<Unit> {
        val manifest = """
            id: refs-2026
            contributors:
              - name: Ivanov I. I.
              - name: { en: Anna Smith }
                orcid: "0000-0002-1825-0097"
        """.trimIndent()
        val profile = "id: demo-journal\nversion: 1\nchecks:\n  \"cite.nodoi\": { maxShare: 0.2 }\n"
        val context = checkContext(root, manifest, profile, document = document("", diagnostics = diagnostics, bibliography = bibliography))
        val results = runChecks(context, referenceChecks).results
        assertTrue(results.all { !it.diagnostic.hint.isNullOrBlank() })
        assertEquals(
            listOf(
                "cite.doi.format WARNING: The DOI '10.1/x' of the source 'other6' is not a DOI.",
                "cite.doi.format WARNING: The sources 'own1', 'other5' have the same DOI '10.1000/a'.",
                "cite.fields WARNING: The source 'other4' has no container-title.",
                "cite.fields WARNING: The source 'other6' has no title.",
                "cite.keys ERROR: Unknown key.",
                "cite.keys WARNING: Unused source.",
                "cite.nodoi INFO: 1 of 4 journal articles have no DOI: 'other4'.",
                "cite.selfcitation INFO: 2 of 6 sources (33%) have an author of the package, more than 30%: 'own1', 'own2'.",
            ),
            results.map { "${it.check} ${it.diagnostic.severity}: ${it.diagnostic.message}" }.sorted(),
        )
    }

    @Test
    fun namesBecomeSurnameAndInitial() {
        assertEquals(PersonKey("ivanov", "i"), personKey("Ivanov I. I."))
        assertEquals(PersonKey("ivanov", "i"), personKey("Ivanov, Ivan"))
        assertEquals(PersonKey("terentiev", "s"), personKey("Serhii Terentiev"))
        assertEquals(PersonKey("muller", "j"), personKey("Jörg Müller"))
        assertEquals(PersonKey("иванов", "и"), personKey("Иванов И.И."))
        assertNull(personKey("Plato"))
    }
}
