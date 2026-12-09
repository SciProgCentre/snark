// LLM generated code: metamorphic topology test and coherence check of R1-11 T1–T3.
package space.kscience.snark.ktor.topology

import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.*
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.parseDirectory
import space.kscience.snark.html.static.staticSite
import space.kscience.snark.ktor.site
import java.net.URI
import kotlin.io.path.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * R1-11 T1–T3. The test site is rendered once as a static site and once in the Ktor test host.
 *
 * * T2 compares every page of the two topologies after each locator is replaced by the name of the page it leads to
 *   (σ), and looks for leaked `snark://`, `${resolve` and topology addresses (Proposition 4(a) of the paper).
 * * T3 follows every locator of every page in each topology and checks that it leads to the page it names and that
 *   the anchor exists there (Definition 13).
 *
 * Reports are written to `build/topology/`. Tests of properties that fail because of known defects are disabled and
 * name the task that fixes them.
 */
class TopologyConformanceTest {

    @Test
    fun siteRendersAndReportsAreWritten() {
        assertTrue(result.static.pages.isNotEmpty(), "No pages rendered")
        assertEquals(result.static.pages.map { it.name }.toSet(), result.ktor.pages.map { it.name }.toSet(), "Pages")
        // T9: every page names itself in `head`, the same in both topologies
        listOf(result.static, result.ktor).forEach { topology ->
            topology.pages.forEach { page ->
                val meta = topology.documents.getValue(page.name).select("head > meta[name=snark:page]")
                assertEquals(listOf(page.name.replace('/', '.')), meta.map { it.attr("content") }, "${topology.id} ${page.name}")
            }
        }
        assertTrue(reportDirectory.resolve("prop4.json").exists())
        assertTrue(reportDirectory.resolve("coherence-static.json").exists())
        assertTrue(reportDirectory.resolve("coherence-ktor.json").exists())
    }

    /** Pages whose defects are fixed: the same in both topologies (T2) and with working links (T3). */
    @Test
    fun fixedPagesConform() {
        val fixed = listOf(
            "blog", "blog/first", "blog/second", // T4: anchors and relative links in a `route {}` block
            "sub/blog/first", // T5: a `route {}` block in a sub-site
            "sub/inner", // T6: a sub-site of the second level
            "", // T6a: links to the index pages of `route {}` blocks and sub-sites
            "assets", // T7: locators in every position
            "meta", // T8: the same page metadata keys
        )
        assertEquals(emptyList(), result.mismatches.filter { it.page in fixed }, "Mismatches")
        assertEquals(emptyList(), result.leaks.filter { it.page in fixed }, "Leaks")
        val violations = result.static.violations + result.ktor.violations
        assertEquals(emptyList(), violations.filter { it.page in fixed }, "Violations")
        // T8: the page metadata of a page in a `route {}` block of a sub-site
        listOf(result.static, result.ktor).forEach { topology ->
            val page = topology.documents.getValue("sub/blog/first")
            assertEquals("sub.blog.first", page.selectFirst("p.page-name")?.text(), topology.id)
            assertEquals("blog.first", page.selectFirst("p.page-route")?.text(), topology.id)
        }
    }

    @Test
    fun topologiesAgree() {
        assertEquals(emptyList(), result.mismatches, "Mismatches")
        assertEquals(emptyList(), result.leaks, "Leaks")
    }

    @Test
    fun staticSiteIsCoherent() {
        assertEquals(emptyList(), result.static.violations)
    }

    @Test
    fun ktorSiteIsCoherent() {
        assertEquals(emptyList(), result.ktor.violations)
    }

    /** A rendered topology: its pages, the page documents and a way to fetch any address of the site. */
    internal class Topology(
        val id: String,
        val base: String,
        val pages: List<PageRecord>,
        val documents: Map<String, Document>,
        val pageUrls: Map<String, String>,
        val fetch: (String) -> String?,
    ) {
        /** The name of the page or file an address leads to in this topology, or `null` for an address outside it. */
        fun nameOf(address: String): String? {
            if (!address.startsWith(base)) return null
            val (path, anchor) = address.removePrefix(base).removePrefix("/").split('#', limit = 2)
                .let { it[0] to it.getOrNull(1) }
            val name = path.removeSuffix("/").removeSuffix(".html").let {
                if (it == "index") "" else it.removeSuffix("/index")
            }
            return "name:$name" + (anchor?.let { "#$it" } ?: "")
        }

        val violations = mutableListOf<Violation>()
    }

    internal data class Locator(val element: Element, val attribute: String, val value: String)
    internal data class Mismatch(val page: String, val path: String, val static: String, val ktor: String, val cause: String)
    internal data class Leak(val topology: String, val page: String, val path: String, val value: String)
    internal data class Violation(val page: String, val locator: String, val kind: String, val target: String?)

    internal class Result(val static: Topology, val ktor: Topology, val mismatches: List<Mismatch>, val leaks: List<Leak>)

    companion object {
        private val siteDirectory = Path("src/jvmTest/resources/topology-site")
        private val reportDirectory = Path("build/topology")
        private const val STATIC_BASE = "https://static.test"
        private const val KTOR_BASE = "http://localhost"

        /** Locator positions of T2: tag to attributes. */
        private val positions = mapOf(
            "a" to listOf("href"), "area" to listOf("href"), "link" to listOf("href"),
            "img" to listOf("src", "srcset"), "script" to listOf("src"), "iframe" to listOf("src"),
            "source" to listOf("src", "srcset"), "audio" to listOf("src"), "video" to listOf("src", "poster"),
            "track" to listOf("src"), "embed" to listOf("src"), "form" to listOf("action"), "object" to listOf("data"),
        )

        private fun isPosition(element: Element, attribute: String) =
            positions[element.tagName()]?.contains(attribute) == true

        /** Every locator of a page; a `srcset` gives one locator per candidate. */
        private fun locators(document: Document): List<Locator> = document.allElements.flatMap { element ->
            positions[element.tagName()].orEmpty().filter { element.hasAttr(it) }.flatMap { attribute ->
                val value = element.attr(attribute)
                if (attribute == "srcset") {
                    value.split(',').map { it.trim().substringBefore(' ') }.map { Locator(element, attribute, it) }
                } else listOf(Locator(element, attribute, value))
            }
        }

        private fun resolve(pageUrl: String, value: String): String =
            runCatching { URI(pageUrl).resolve(value).toString() }.getOrDefault(value)

        /** The page with every locator replaced by σ of its address; whitespace collapsed. */
        private fun normalized(topology: Topology, page: String): Document {
            val document = topology.documents.getValue(page).clone()
            val pageUrl = topology.pageUrls.getValue(page)
            document.allElements.forEach { element ->
                positions[element.tagName()].orEmpty().filter { element.hasAttr(it) }.forEach { attribute ->
                    val value = element.attr(attribute)
                    val mapped = if (attribute == "srcset") {
                        value.split(',').joinToString(", ") { candidate ->
                            val url = candidate.trim().substringBefore(' ')
                            candidate.trim().replaceFirst(url, topology.nameOf(resolve(pageUrl, url)) ?: url)
                        }
                    } else topology.nameOf(resolve(pageUrl, value)) ?: value
                    element.attr(attribute, mapped)
                }
            }
            return document
        }

        private fun Element.signature(): String =
            tagName() + attributes().sortedBy { it.key }.joinToString("") { " ${it.key}=\"${it.value}\"" } +
                    " | " + ownText().replace(Regex("""\s+"""), " ").trim()

        private fun cause(static: String, ktor: String): String = when {
            listOf(static, ktor).any { "snark://" in it || "\${" in it } -> "unprocessed"
            listOf(static, ktor).all { "name:" in it } -> "wrong-name"
            static.substringAfter(" | ") != ktor.substringAfter(" | ") -> "topology-value"
            else -> "other"
        }

        /** T2: page-by-page comparison of the normalized pages. */
        private fun compare(static: Topology, ktor: Topology): List<Mismatch> =
            static.pages.map { it.name }.filter { it in ktor.documents }.sorted().flatMap { page ->
                val left = normalized(static, page).allElements
                val right = normalized(ktor, page).allElements
                if (left.size != right.size) {
                    listOf(Mismatch(page, "html", "${left.size} elements", "${right.size} elements", "other"))
                } else left.zip(right).filter { (l, r) -> l.signature() != r.signature() }.map { (l, r) ->
                    Mismatch(page, l.cssSelector(), l.signature(), r.signature(), cause(l.signature(), r.signature()))
                }
            }

        /** T2: `snark://` and `${resolve` anywhere, topology addresses outside locator positions. */
        private fun leaks(topology: Topology, others: List<String>): List<Leak> =
            topology.pages.map { it.name }.sorted().flatMap { page ->
                topology.documents.getValue(page).allElements.flatMap { element ->
                    val values = element.attributes().map { Triple(it.key, it.value, isPosition(element, it.key)) } +
                            Triple("#text", element.ownText(), false)
                    values.filter { (_, value, position) ->
                        "snark://" in value || "\${resolve" in value || (!position && others.any { it in value })
                    }.map { (key, value) -> Leak(topology.id, page, "${element.cssSelector()}@$key", value) }
                }
            }

        /** T3: follow every locator. */
        private fun checkCoherence(topology: Topology) {
            topology.pages.map { it.name }.sorted().forEach { page ->
                val pageUrl = topology.pageUrls.getValue(page)
                locators(topology.documents.getValue(page)).forEach { (element, attribute, value) ->
                    val address = resolve(pageUrl, value)
                    val where = "${element.cssSelector()}@$attribute=$value"
                    val external = address.startsWith("http") && !address.startsWith(topology.base)
                    if (external) return@forEach
                    val body = if (address.startsWith(topology.base)) topology.fetch(address.substringBefore('#')) else null
                    val intended = element.attr("data-target").ifEmpty { null }
                    if (body == null) {
                        topology.violations += Violation(page, where, "missing", intended)
                        return@forEach
                    }
                    if (!body.trimStart().startsWith("<!DOCTYPE html")) return@forEach
                    val target = Jsoup.parse(body)
                    // T9: a page names itself in `snark:page`, a dotted name; targets are written with `/`
                    val actual = target.selectFirst("head > meta[name=snark:page]")?.attr("content")
                    if (intended != null && actual != intended.replace('/', '.')) {
                        topology.violations += Violation(page, where, "wrong-page", intended)
                        return@forEach
                    }
                    val anchor = address.substringAfter('#', "")
                    if (anchor.isNotEmpty() && target.getElementById(anchor) == null) {
                        topology.violations += Violation(page, where, "missing-anchor", intended)
                    }
                }
            }
        }

        private fun commit(): String = runCatching {
            ProcessBuilder("git", "rev-parse", "--short", "HEAD").redirectErrorStream(true).start()
                .inputStream.bufferedReader().readText().trim()
        }.getOrDefault("unknown")

        private fun JsonObjectBuilder.counts(topology: Topology) {
            put("pages", topology.pages.size)
            put("positions", topology.documents.values.sumOf { locators(it).size })
        }

        private fun writeReports(result: Result) {
            reportDirectory.createDirectories()
            val json = Json { prettyPrint = true }
            val commit = commit()
            val prop4 = buildJsonObject {
                put("commit", commit)
                putJsonObject("static") { counts(result.static) }
                putJsonObject("ktor") { counts(result.ktor) }
                put("mismatchedPages", result.mismatches.map { it.page }.distinct().size)
                put("mismatches", result.mismatches.size)
                putJsonObject("mismatchCauses") {
                    listOf("wrong-name", "topology-value", "unprocessed", "volatile", "other").forEach { cause ->
                        put(cause, result.mismatches.count { it.cause == cause })
                    }
                }
                put("leaks", result.leaks.size)
                putJsonArray("mismatchList") {
                    result.mismatches.forEach {
                        addJsonObject {
                            put("page", it.page); put("path", it.path); put("cause", it.cause)
                            put("static", it.static); put("ktor", it.ktor)
                        }
                    }
                }
                putJsonArray("leakList") {
                    result.leaks.forEach {
                        addJsonObject {
                            put("topology", it.topology); put("page", it.page); put("path", it.path); put("value", it.value)
                        }
                    }
                }
            }
            reportDirectory.resolve("prop4.json").writeText(json.encodeToString(JsonObject.serializer(), prop4) + "\n")
            listOf(result.static, result.ktor).forEach { topology ->
                val report = buildJsonObject {
                    put("commit", commit)
                    put("topology", topology.id)
                    counts(topology)
                    putJsonObject("violations") {
                        put("missing", topology.violations.count { it.kind == "missing" })
                        put("wrongPage", topology.violations.count { it.kind == "wrong-page" })
                        put("missingAnchor", topology.violations.count { it.kind == "missing-anchor" })
                    }
                    putJsonArray("violationList") {
                        topology.violations.forEach {
                            addJsonObject {
                                put("page", it.page); put("locator", it.locator); put("kind", it.kind)
                                put("target", it.target)
                            }
                        }
                    }
                }
                reportDirectory.resolve("coherence-${topology.id}.json")
                    .writeText(json.encodeToString(JsonObject.serializer(), report) + "\n")
            }
        }

        @OptIn(ExperimentalPathApi::class)
        private fun render(): Result {
            val snark = Context { plugin(SnarkHtml) }.request(SnarkHtml)
            val data = snark.parseDirectory(siteDirectory)

            // static site
            val output = reportDirectory.resolve("static-site")
            output.deleteRecursively()
            val staticPages = mutableListOf<PageRecord>()
            snark.staticSite(data, output, siteUri = STATIC_BASE, content = recorded(topologySite, emptyList(), staticPages))
            fun staticFile(record: PageRecord) = if (record.index) {
                if (record.name.isEmpty()) "index.html" else "${record.name}/index.html"
            } else "${record.name}.html"
            val static = Topology(
                id = "static",
                base = STATIC_BASE,
                // the static site is traversed twice: the first pass collects the page files
                pages = staticPages.distinct(),
                documents = staticPages.associate { it.name to Jsoup.parse(output.resolve(staticFile(it)).readText()) },
                pageUrls = staticPages.associate { it.name to "$STATIC_BASE/${staticFile(it)}" },
                fetch = { address ->
                    val path = address.removePrefix(STATIC_BASE).removePrefix("/")
                    val file = output.resolve(if (path.isEmpty() || path.endsWith("/")) "${path}index.html" else path)
                    if (file.isRegularFile()) file.readText() else null
                },
            )

            // Ktor test host: every address of the site is fetched once while the host runs
            val ktorPages = mutableListOf<PageRecord>()
            val responses = mutableMapOf<String, String?>()
            testApplication {
                application {
                    routing { site(snark.context, data, content = recorded(topologySite, emptyList(), ktorPages)) }
                }
                startApplication()
                suspend fun get(path: String): String? = client.get(path).let {
                    if (it.status == HttpStatusCode.OK) it.bodyAsText() else null
                }
                ktorPages.forEach { responses["$KTOR_BASE/${it.name}"] = get("/${it.name}") }
                val linked = ktorPages.flatMap { record ->
                    locators(Jsoup.parse(responses.getValue("$KTOR_BASE/${record.name}") ?: ""))
                        .map { resolve("$KTOR_BASE/${record.name}", it.value).substringBefore('#') }
                }.filter { it.startsWith(KTOR_BASE) }.distinct()
                linked.filter { it !in responses }.forEach { responses[it] = get(it.removePrefix(KTOR_BASE).ifEmpty { "/" }) }
            }
            val ktor = Topology(
                id = "ktor",
                base = KTOR_BASE,
                pages = ktorPages.toList(),
                documents = ktorPages.associate { it.name to Jsoup.parse(responses["$KTOR_BASE/${it.name}"] ?: "") },
                pageUrls = ktorPages.associate { it.name to "$KTOR_BASE/${it.name}" },
                fetch = { responses[it] },
            )

            val result = Result(
                static, ktor, compare(static, ktor),
                leaks(static, listOf(STATIC_BASE, KTOR_BASE)) + leaks(ktor, listOf(STATIC_BASE, KTOR_BASE)),
            )
            checkCoherence(static)
            checkCoherence(ktor)
            writeReports(result)
            return result
        }

        private val result: Result by lazy { render() }
    }
}
