package space.kscience.snark.check

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.jsoup.parser.Parser
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.double
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.html.document.BibliographyEntry
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity
import java.io.IOException
import java.net.URLEncoder
import java.text.Normalizer
import java.util.Locale
import kotlin.coroutines.cancellation.CancellationException

// LLM generated code: the network checks of R0-07 T6

/** A DOI in a URL path: encoded, but with its slashes kept. */
private fun encodeDoi(doi: String): String =
    URLEncoder.encode(doi, Charsets.UTF_8).replace("%2F", "/").replace("+", "%20")

/**
 * The Crossref record of [doi] (`message` of `GET https://api.crossref.org/works/{doi}`), `null` if Crossref does
 * not know it. The `mailto` of the profile (`crossref.mailto`) puts the requests into the polite pool.
 */
internal suspend fun crossrefWork(context: CheckContext, doi: String): JsonObject? {
    val mailto = context.profile.meta["crossref.mailto"].string
        ?.let { "?mailto=" + URLEncoder.encode(it, Charsets.UTF_8) }.orEmpty()
    val response = context.http.get("https://api.crossref.org/works/${encodeDoi(doi)}$mailto")
    return when (response.status) {
        200 -> Json.parseToJsonElement(response.body).jsonObject["message"]?.jsonObject
        404 -> null
        else -> throw IOException("Crossref answered ${response.status} for '$doi'")
    }
}

/** Whether [doi] is registered with any agency, by the Handle API of doi.org (`responseCode` 1). */
internal suspend fun doiRegistered(context: CheckContext, doi: String): Boolean {
    val response = context.http.get("https://doi.org/api/handles/${encodeDoi(doi)}")
    return when (response.status) {
        200 -> Json.parseToJsonElement(response.body).jsonObject["responseCode"]?.jsonPrimitive?.intOrNull == 1
        404 -> false
        else -> throw IOException("doi.org answered ${response.status} for '$doi'")
    }
}

/** Sources with a well-formed DOI, each with the DOI. */
private fun CheckContext.sourcesWithDoi(): List<Pair<BibliographyEntry, String>> =
    document.bibliography.mapNotNull { entry -> entry.doi()?.takeIf { DOI_FORM.matches(it) }?.let { entry to it } }

/** Runs [block] for every item at once; the client limits how many requests really run together. */
private suspend fun <T, R> List<T>.mapConcurrently(block: suspend (T) -> R): List<R> =
    coroutineScope { map { async { block(it) } }.awaitAll() }

/** `cite.doi.exists`: the DOI of a source is registered: in Crossref, otherwise with another agency (doi.org). */
public object CiteDoiExistsCheck : PackageCheck {
    override val id: String = "cite.doi.exists"
    override val group: String = "references"
    override val network: Boolean = true

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> =
        context.sourcesWithDoi().mapConcurrently { (entry, doi) ->
            if (crossrefWork(context, doi) != null || doiRegistered(context, doi)) null else Diagnostic(
                id, Severity.WARNING, "The DOI '$doi' of the source '${entry.key}' is not registered.", null,
                hint = "Check the DOI against the publisher's page of the work.",
            )
        }.filterNotNull()
}

/** A title for comparison: without markup, diacritics, case and punctuation. */
internal fun normalizeTitle(title: String): String =
    Normalizer.normalize(Parser.unescapeEntities(title.replace(Regex("<[^>]+>"), ""), false), Normalizer.Form.NFD)
        .replace(Regex("""\p{M}"""), "").lowercase(Locale.ROOT)
        .replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()

/** The similarity of two titles from 0 to 1: one minus the edit distance of the normalized titles over the longer. */
internal fun titleSimilarity(first: String, second: String): Double {
    val a = normalizeTitle(first)
    val b = normalizeTitle(second)
    if (a.isEmpty() || b.isEmpty()) return 0.0
    var previous = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val current = IntArray(b.length + 1)
        current[0] = i
        for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + cost)
        }
        previous = current
    }
    return 1.0 - previous[b.length].toDouble() / maxOf(a.length, b.length)
}

/** The first year of a CSL or Crossref date (`{"date-parts": [[2020, 5]]}`). */
private fun JsonObject.year(field: String): Int? = runCatching {
    this[field]?.jsonObject?.get("date-parts")?.jsonArray?.get(0)?.jsonArray?.get(0)?.jsonPrimitive?.intOrNull
}.getOrNull()

private fun JsonObject.texts(field: String): List<String> =
    (this[field] as? JsonArray)?.mapNotNull { runCatching { it.jsonPrimitive.content }.getOrNull() } ?: emptyList()

/**
 * `cite.metadata.match`: a source with a DOI has the title and the year of the Crossref record, so the DOI leads to
 * the cited work. Titles match when their [similarity][titleSimilarity] is at least `minSimilarity` (0.8); the
 * year matches the issue, print or online year of the record. Names are not transliterated.
 */
public object CiteMetadataMatchCheck : PackageCheck {
    override val id: String = "cite.metadata.match"
    override val group: String = "references"
    override val network: Boolean = true

    public const val DEFAULT_MIN_SIMILARITY: Double = 0.8

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val minSimilarity = config["minSimilarity"].double ?: DEFAULT_MIN_SIMILARITY
        return context.sourcesWithDoi().mapConcurrently { (entry, doi) ->
            val work = crossrefWork(context, doi) ?: return@mapConcurrently emptyList()
            buildList {
                val title = entry.item.text("title")
                val titles = work.texts("title").flatMap { main ->
                    listOf(main) + work.texts("subtitle").map { "$main: $it" }
                }
                if (title != null && titles.isNotEmpty() && titles.maxOf { titleSimilarity(title, it) } < minSimilarity) add(
                    Diagnostic(
                        id, Severity.WARNING,
                        "The DOI '$doi' of the source '${entry.key}' leads to another title: '${titles.first()}'.", null,
                        hint = "Check that the DOI belongs to the cited work.",
                    )
                )
                val year = entry.item.year("issued")
                val years = listOf("issued", "published-print", "published-online").mapNotNull { work.year(it) }.toSet()
                if (year != null && years.isNotEmpty() && year !in years) add(
                    Diagnostic(
                        id, Severity.WARNING,
                        "The source '${entry.key}' has the year $year, the record of '$doi' has ${years.sorted().joinToString(" or ")}.",
                        null, hint = "Correct the year of the entry or its DOI.",
                    )
                )
            }
        }.flatten()
    }
}

/**
 * `cite.retracted`: the Crossref record of a source has an update (`updated-by`, also from Retraction Watch).
 * A retraction, withdrawal, removal or expression of concern is a `WARNING`; a correction is an `INFO`.
 */
public object CiteRetractedCheck : PackageCheck {
    override val id: String = "cite.retracted"
    override val group: String = "references"
    override val network: Boolean = true

    private val retractions = setOf("retraction", "partial_retraction", "withdrawal", "removal", "expression_of_concern")
    private val corrections = setOf("correction", "corrigendum", "erratum", "addendum", "clarification")

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> =
        context.sourcesWithDoi().mapConcurrently { (entry, doi) ->
            val updates = (crossrefWork(context, doi)?.get("updated-by") as? JsonArray).orEmpty()
                .mapNotNull { it as? JsonObject }
            // the same update may come from the publisher and from Retraction Watch
            updates.mapNotNull { update -> update.text("type")?.let { it to update.text("DOI") } }.distinct()
                .mapNotNull { (type, notice) ->
                    val severity = when (type) {
                        in retractions -> Severity.WARNING
                        in corrections -> Severity.INFO
                        else -> return@mapNotNull null
                    }
                    Diagnostic(
                        id, severity,
                        "The source '${entry.key}' ($doi) has a ${type.replace('_', ' ')}" +
                                (notice?.let { " ($it)" } ?: "") + ".",
                        null, hint = "Read the notice and decide whether the citation still stands.",
                    )
                }
        }.flatten()
}

/** The status of [url] by `HEAD`, then `GET` if `HEAD` is refused; `null` if the address can't be reached. */
private suspend fun status(context: CheckContext, url: String): Int? = try {
    val head = context.http.head(url).status
    if (head in 200..399) head else context.http.get(url).status
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    null
}

/**
 * Statuses of [urls]. When none of them could be reached the network itself failed: the check fails, so it is
 * reported as not run instead of every link as broken.
 */
private suspend fun statuses(context: CheckContext, urls: List<String>): Map<String, Int?> {
    val statuses = urls.mapConcurrently { it to status(context, it) }.toMap()
    if (statuses.isNotEmpty() && statuses.values.all { it == null }) throw IOException("No address could be reached")
    return statuses
}

private fun isWebAddress(link: String) = link.startsWith("https://") || link.startsWith("http://")

/** A success or a redirect. */
private fun Int?.isSuccess(): Boolean = this != null && this in 200..399

/** `structure.links.external`: links and images of other sites answer with a success or a redirect. */
public object StructureExternalLinksCheck : PackageCheck {
    override val id: String = "structure.links.external"
    override val group: String = "structure"
    override val network: Boolean = true

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val fragments = context.document.fragments()
        // the first place of each address
        val places = linkedMapOf<String, String?>()
        context.document.body.select("a[href], img[src]").forEach { element ->
            val url = element.attr(if (element.normalName() == "img") "src" else "href").substringBefore('#')
            if (isWebAddress(url) && url !in places) places[url] = fragments[element]
        }
        val statuses = statuses(context, places.keys.sorted())
        return places.mapNotNull { (url, fragment) ->
            val status = statuses[url]
            if (status.isSuccess()) null else Diagnostic(
                id, Severity.WARNING,
                if (status == null) "The address '$url' can't be reached." else "The address '$url' answers $status.",
                fragment?.let { Location(it) },
                hint = "Correct the address or link an archived copy (for example, the Wayback Machine).",
            )
        }
    }
}

/** `artifacts.reachable`: the DOI, SWHID or URL of an artifact resolves. */
public object ArtifactsReachableCheck : PackageCheck {
    override val id: String = "artifacts.reachable"
    override val group: String = "artifacts"
    override val network: Boolean = true

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val refs = context.pkg.descriptor.artifacts.mapIndexedNotNull { index, artifact ->
            artifact.ref?.trim()?.takeIf { it.isNotEmpty() }?.let { index to it }
        }
        val urls = refs.mapNotNull { (_, ref) ->
            when {
                ref.startsWith("swh:") -> "https://archive.softwareheritage.org/api/1/resolve/$ref/"
                isWebAddress(ref) && !ref.contains("doi.org/") -> ref
                else -> null
            }
        }
        val statuses = statuses(context, urls.distinct().sorted())
        return refs.mapConcurrently { (index, ref) ->
            val doi = ref.replace(Regex("""(?i)^(doi:|https?://(dx\.)?doi\.org/)"""), "")
            val reachable = when {
                DOI_FORM.matches(doi) && !isWebAddress(doi) -> doiRegistered(context, doi)
                ref.startsWith("swh:") -> statuses["https://archive.softwareheritage.org/api/1/resolve/$ref/"].isSuccess()
                isWebAddress(ref) -> statuses[ref].isSuccess()
                else -> true // not a reference this check can follow; artifacts.immutable reports it
            }
            if (reachable) null else manifestProblem(
                id, Severity.WARNING, "The reference '$ref' of artifact ${index + 1} does not resolve.",
                "Check the reference; a DOI or a SWHID may take time to register after a deposit.",
            )
        }.filterNotNull()
    }
}

/** The checks that need the network. */
public val networkChecks: List<PackageCheck> = listOf(
    CiteDoiExistsCheck, CiteMetadataMatchCheck, CiteRetractedCheck, StructureExternalLinksCheck, ArtifactsReachableCheck,
)
