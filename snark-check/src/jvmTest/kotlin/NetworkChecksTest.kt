package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.jupiter.api.io.TempDir
import space.kscience.snark.html.document.BibliographyEntry
import space.kscience.snark.html.document.Severity
import java.io.IOException
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the network checks on saved responses (R0-07 T6); no test sends a request
class NetworkChecksTest {

    /** Saved responses by method and URL; an address that is not saved can't be reached. */
    private class StubHttp(private val responses: Map<String, CheckHttpResponse>) : CheckHttp {
        val requested = mutableListOf<String>()
        private fun answer(key: String) = synchronized(this) { requested += key; responses[key] }
            ?: throw IOException("No route to '$key'")

        override suspend fun get(url: String) = answer("GET $url")
        override suspend fun head(url: String) = answer("HEAD $url")
    }

    private fun saved(name: String, date: String = "2026-11-01") =
        CheckHttpResponse(200, javaClass.getResource("/http/$name")!!.readText(), date)

    private fun status(status: Int, date: String = "2026-11-01") = CheckHttpResponse(status, "", date)

    private val crossref = "https://api.crossref.org/works/"
    private val mailto = "?mailto=editor%40example.org"
    private val commit = "0123456789abcdef0123456789abcdef01234567"

    private val responses = mapOf(
        "GET ${crossref}10.1371/journal.pcbi.1003285$mailto" to saved("crossref-10.1371_journal.pcbi.1003285.json"),
        // the oldest response gives the date of the report
        "GET ${crossref}10.1021/am300292v$mailto" to saved("crossref-10.1021_am300292v.json", "2026-10-20"),
        "GET ${crossref}10.5281/zenodo.3242074$mailto" to status(404),
        "GET https://doi.org/api/handles/10.5281/zenodo.3242074" to saved("handle-10.5281_zenodo.3242074.json"),
        "GET ${crossref}10.1000/ghost$mailto" to status(404),
        "GET https://doi.org/api/handles/10.1000/ghost" to CheckHttpResponse(404, javaClass.getResource("/http/handle-missing.json")!!.readText(), "2026-11-01"),
        "HEAD https://example.org/ok" to status(200),
        "HEAD https://example.org/head-refused" to status(405),
        "GET https://example.org/head-refused" to status(200),
        "HEAD https://example.org/gone" to status(404),
        "GET https://example.org/gone" to status(404),
        "HEAD https://example.org/code/$commit" to status(404),
        "GET https://example.org/code/$commit" to status(404),
        "HEAD https://archive.softwareheritage.org/api/1/resolve/swh:1:rev:$commit/" to status(200),
    )

    private fun entry(key: String, doi: String, title: String, year: Int) = BibliographyEntry(
        key, null, "", Json.parseToJsonElement(
            """{"type": "article-journal", "title": "$title", "DOI": "$doi", "issued": {"date-parts": [[$year]]}}"""
        ).jsonObject,
    )

    private val bibliography = listOf(
        entry("sandve", "10.1371/journal.pcbi.1003285", "Ten simple rules for reproducible computational research", 2013),
        entry("retracted", "https://doi.org/10.1021/am300292v",
            "Flexible and microporous chitosan hydrogel/nano ZnO composite bandages for wound dressing: " +
                    "in vitro and in vivo evaluation", 2012),
        // not in Crossref, registered by DataCite
        entry("zenodo", "10.5281/zenodo.3242074", "A data set", 2019),
        entry("ghost", "10.1000/ghost", "A work that does not exist", 2020),
        // a real DOI of another work: an invented reference
        entry("wrong", "10.1371/journal.pcbi.1003285", "Deep learning for cat recognition", 2020),
    )

    private val body = """
        <p id="intro"><a href="https://example.org/ok">a</a> <a href="https://example.org/head-refused#x">b</a>
        <a href="https://example.org/gone">c</a> <img src="https://dead.example/x.png" alt="x"> <a href="#intro">d</a></p>
    """.trimIndent()

    private val manifest = """
        id: network-2026
        artifacts:
          - { kind: data, ref: "10.5281/zenodo.3242074", license: CC0-1.0 }
          - { kind: code, ref: "https://example.org/code/$commit", license: MIT }
          - { kind: code, ref: "swh:1:rev:$commit", license: MIT }
    """.trimIndent()

    private val profile = "id: demo-journal\nversion: 1\ncrossref: { mailto: editor@example.org }\n"

    @Test
    fun networkChecksReadSavedResponses(@TempDir root: Path) = runBlocking<Unit> {
        val http = StubHttp(responses)
        val context = checkContext(root, manifest, profile, document = document(body, bibliography = bibliography))
            .copy(offline = false, http = http)
        val report = runChecks(context, networkChecks)

        assertEquals(
            listOf(
                "artifacts.reachable WARNING: The reference 'https://example.org/code/$commit' of artifact 2 does not resolve.",
                "cite.doi.exists WARNING: The DOI '10.1000/ghost' of the source 'ghost' is not registered.",
                "cite.metadata.match WARNING: The DOI '10.1371/journal.pcbi.1003285' of the source 'wrong' leads to another title: 'Ten Simple Rules for Reproducible Computational Research'.",
                "cite.metadata.match WARNING: The source 'wrong' has the year 2020, the record of '10.1371/journal.pcbi.1003285' has 2013.",
                "cite.retracted WARNING: The source 'retracted' (10.1021/am300292v) has a retraction (10.1021/acsami.9b11759).",
                "structure.links.external WARNING: The address 'https://dead.example/x.png' can't be reached.",
                "structure.links.external WARNING: The address 'https://example.org/gone' answers 404.",
            ),
            report.results.map { "${it.check} ${it.diagnostic.severity}: ${it.diagnostic.message}" }.sorted(),
        )
        assertEquals("2026-10-20", report.dataDate)
        assertTrue("\"dataDate\": \"2026-10-20\"" in report.toJson())
        // a DOI found in Crossref is not looked up at doi.org; the anchor is not requested
        assertTrue(http.requested.none { "handles/10.1371" in it || "#" in it }, http.requested.toString())
    }

    @Test
    fun aFailedNetworkIsNotRunNotBroken(@TempDir root: Path) = runBlocking<Unit> {
        val context = checkContext(root, "id: offline-2026", document = document(body))
            .copy(offline = false, http = StubHttp(emptyMap()))
        val report = runChecks(context, listOf(StructureExternalLinksCheck))
        assertEquals(listOf(Severity.NOT_RUN), report.results.map { it.diagnostic.severity })
        assertEquals(null, report.dataDate)
    }
}
