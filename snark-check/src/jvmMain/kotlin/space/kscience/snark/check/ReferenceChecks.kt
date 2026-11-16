package space.kscience.snark.check

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.double
import space.kscience.dataforge.meta.get
import space.kscience.snark.html.document.BibliographyEntry
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Severity
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

// LLM generated code: the reference checks without the network of R0-07 T5

/** `cite.keys`: problems of citations and the bibliography found while the document is rendered. */
public object CiteKeysCheck : RenderingDiagnosticsCheck(
    "cite.keys", listOf("cite."), "Correct the citation key or the bibliography file.", group = "references",
)

internal fun JsonObject.text(field: String): String? =
    (this[field] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }

private fun JsonObject.people(field: String): List<JsonObject> =
    (this[field] as? JsonArray)?.mapNotNull { it as? JsonObject } ?: emptyList()

/** The DOI of an entry without a resolver prefix, or `null`. */
internal fun BibliographyEntry.doi(): String? =
    item.text("DOI")?.trim()?.replace(DOI_PREFIX, "")

/** The form of a DOI: `10.<prefix>/<suffix>`. */
internal val DOI_FORM = Regex("""10\.\d{4,9}/\S+""")

private val DOI_PREFIX = Regex("""(?i)^(doi:|https?://(dx\.)?doi\.org/)""")

/**
 * `cite.fields`: an entry has authors (or editors), a year, a title and, for its type, the source: the journal or
 * the book of a part, the publisher of a book, report or thesis, the address of a web page.
 */
public object CiteFieldsCheck : PackageCheck {
    override val id: String = "cite.fields"
    override val group: String = "references"
    override val network: Boolean = false

    private val sources = mapOf(
        "article-journal" to "container-title", "article-magazine" to "container-title",
        "article-newspaper" to "container-title", "chapter" to "container-title",
        "paper-conference" to "container-title", "book" to "publisher", "report" to "publisher",
        "thesis" to "publisher", "webpage" to "URL",
    )

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> =
        context.document.bibliography.mapNotNull { entry ->
            val item = entry.item
            val missing = buildList {
                if (item.people("author").isEmpty() && item.people("editor").isEmpty()) add("author")
                if (item["issued"] == null) add("year")
                if (item.text("title") == null) add("title")
                sources[item.text("type")]?.let { if (item.text(it) == null) add(it) }
            }
            if (missing.isEmpty()) null else Diagnostic(
                id, Severity.WARNING, "The source '${entry.key}' has no ${missing.joinToString(", ")}.", null,
                hint = "Complete the entry '${entry.key}' in the bibliography file.",
            )
        }
}

/** `cite.doi.format`: a DOI has the form `10.<prefix>/<suffix>`, and no two entries have the same DOI. */
public object CiteDoiFormatCheck : PackageCheck {
    override val id: String = "cite.doi.format"
    override val group: String = "references"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> = buildList {
        val entries = context.document.bibliography.mapNotNull { entry -> entry.doi()?.let { entry to it } }
        entries.forEach { (entry, doi) ->
            if (!DOI_FORM.matches(doi)) add(
                Diagnostic(
                    id, Severity.WARNING, "The DOI '$doi' of the source '${entry.key}' is not a DOI.", null,
                    hint = "Write the DOI as `10.1000/xyz123`, without spaces.",
                )
            )
        }
        // a DOI is not case sensitive
        entries.groupBy { it.second.lowercase(Locale.ROOT) }.values.filter { it.size > 1 }.forEach { same ->
            val keys = same.map { it.first.key }
            add(
                Diagnostic(
                    id, Severity.WARNING, "The sources ${keys.joinToString { "'$it'" }} have the same DOI '${same.first().second}'.",
                    null, hint = "Keep one entry for the work and cite it by one key.",
                )
            )
        }
    }
}

/**
 * A person as a surname and the first initial, normalized: lower case, without diacritics and punctuation. Names
 * in different scripts are not transliterated, so "Иванов" and "Ivanov" are different people.
 */
internal data class PersonKey(val family: String, val initial: String)

private fun normalize(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD).replace(Regex("""\p{M}"""), "")
        .lowercase(Locale.ROOT).replace(Regex("""[^\p{L}]"""), "")

/**
 * The key of a name as a manifest writes it: "Family, Given", "Family I. I." (initials after the surname) or
 * "Given Family".
 */
internal fun personKey(name: String): PersonKey? {
    val (family, given) = if (',' in name) {
        name.substringBefore(',') to name.substringAfter(',')
    } else {
        val words = name.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.size < 2) return null
        if (INITIAL.matches(words[1])) words[0] to words.drop(1).joinToString(" ")
        else words.last() to words.dropLast(1).joinToString(" ")
    }
    val key = PersonKey(normalize(family), normalize(given).take(1))
    return key.takeIf { it.family.isNotEmpty() && it.initial.isNotEmpty() }
}

private val INITIAL = Regex("""\p{L}\.(\p{L}\.)*""")

private fun JsonObject.personKey(): PersonKey? {
    val family = text("family") ?: return text("literal")?.let { personKey(it) }
    return PersonKey(normalize(family), normalize(text("given").orEmpty()).take(1)).takeIf { it.initial.isNotEmpty() }
}

/** An ORCID without the resolver prefix. */
private fun orcid(value: String?): String? = value?.trim()?.substringAfterLast('/')?.uppercase()?.takeIf { it.isNotEmpty() }

/**
 * `cite.selfcitation`: the share of sources that have an author of the package is above `maxShare` (0.3).
 * A source author is an author of the package if their ORCID is the same or, without ORCID, the surname and the
 * first initial are.
 */
public object CiteSelfCitationCheck : PackageCheck {
    override val id: String = "cite.selfcitation"
    override val group: String = "references"
    override val network: Boolean = false

    public const val DEFAULT_MAX_SHARE: Double = 0.3

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val entries = context.document.bibliography
        if (entries.isEmpty()) return emptyList()
        val contributors = context.pkg.descriptor.contributors
        val orcids = contributors.mapNotNull { orcid(it.orcid) }.toSet()
        val names = contributors.flatMap { it.name.values.values }.mapNotNull { personKey(it) }.toSet()
        val own = entries.filter { entry ->
            (entry.item.people("author") + entry.item.people("editor")).any { person ->
                val id = orcid(person.text("ORCID"))
                if (id != null) id in orcids else person.personKey() in names
            }
        }
        val maxShare = config["maxShare"].double ?: DEFAULT_MAX_SHARE
        val share = own.size.toDouble() / entries.size
        return if (share <= maxShare) emptyList() else listOf(
            Diagnostic(
                id, Severity.INFO,
                "${own.size} of ${entries.size} sources (${(share * 100).roundToInt()}%) have an author of the package, " +
                        "more than ${(maxShare * 100).roundToInt()}%: ${own.joinToString { "'${it.key}'" }}.",
                null, hint = "Check that each of these citations is needed.",
            )
        )
    }
}

/** `cite.nodoi`: the share of journal articles without a DOI is above `maxShare` (0.5). */
public object CiteNoDoiCheck : PackageCheck {
    override val id: String = "cite.nodoi"
    override val group: String = "references"
    override val network: Boolean = false

    public const val DEFAULT_MAX_SHARE: Double = 0.5

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val articles = context.document.bibliography.filter { it.item.text("type") == "article-journal" }
        if (articles.isEmpty()) return emptyList()
        val without = articles.filter { it.doi() == null }
        val maxShare = config["maxShare"].double ?: DEFAULT_MAX_SHARE
        val share = without.size.toDouble() / articles.size
        return if (share <= maxShare) emptyList() else listOf(
            Diagnostic(
                id, Severity.INFO,
                "${without.size} of ${articles.size} journal articles have no DOI: ${without.joinToString { "'${it.key}'" }}.",
                null, hint = "Add the DOIs: they let readers and checks find the works.",
            )
        )
    }
}

/** The checks of the `references` group that work without the network. */
public val referenceChecks: List<PackageCheck> =
    listOf(CiteKeysCheck, CiteFieldsCheck, CiteDoiFormatCheck, CiteSelfCitationCheck, CiteNoDoiCheck)
