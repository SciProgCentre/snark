package space.kscience.snark.jats

import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.Null
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Severity
import space.kscience.snark.pkg.Affiliation
import space.kscience.snark.pkg.Contributor
import space.kscience.snark.pkg.Localized
import space.kscience.snark.pkg.localizedText
import java.time.LocalDate
import java.time.format.DateTimeParseException

// LLM generated code: the JATS front matter from the manifest and the journal profile (R0-09 T1)

/** CRediT roles by the identifier a manifest uses, as `vocab-term` of a JATS `role`. */
private val CREDIT_ROLES: Map<String, String> = mapOf(
    "conceptualization" to "Conceptualization",
    "data-curation" to "Data curation",
    "formal-analysis" to "Formal analysis",
    "funding-acquisition" to "Funding acquisition",
    "investigation" to "Investigation",
    "methodology" to "Methodology",
    "project-administration" to "Project administration",
    "resources" to "Resources",
    "software" to "Software",
    "supervision" to "Supervision",
    "validation" to "Validation",
    "visualization" to "Visualization",
    "writing-original-draft" to "Writing – original draft",
    "writing-review-editing" to "Writing – review & editing",
)

private const val CREDIT = "https://credit.niso.org/"

/** A value of the profile or the manifest, unless it is absent or written as `null`. */
private fun Meta?.present(): Meta? = this?.takeUnless { it.items.isEmpty() && (it.value == null || it.value == Null) }

private fun <T> Localized<T>?.main(context: JatsContext): T? = this?.resolve(context.language)

internal fun JatsContext.front(): XmlElement = XmlElement("front").apply {
    children += journalMeta()
    children += articleMeta()
}

private fun JatsContext.journalMeta(): XmlElement = XmlElement("journal-meta").apply {
    val journal = profile.meta["journal"]
    text("journal-id", profile.id, "journal-id-type" to "publisher-id")
    journal?.get("title").localizedText()?.let { title ->
        // the key of the title that `main` picks: the package language, the title without a language, the first one
        val values = title.values
        val mainKey = language?.takeIf { it in values } ?: Localized.NO_LANGUAGE.takeIf { it in values } ?: values.keys.first()
        element("journal-title-group") {
            text("journal-title", values.getValue(mainKey))
            values.filterKeys { it != mainKey && it != Localized.NO_LANGUAGE }.forEach { (language, text) ->
                element("trans-title-group", "xml:lang" to language) { text("trans-title", text) }
            }
        }
    }
    val issn = journal?.get("issn").present()
    when {
        issn == null -> diagnostics += Diagnostic(
            "jats.issn.missing", Severity.WARNING,
            "The journal profile has no ISSN, which JATS Journal Publishing requires.", null,
            hint = "Add `journal.issn` to the profile: one ISSN, or one per format as `{ print: ..., electronic: ... }`.",
        )
        issn.items.isEmpty() -> text("issn", issn.string!!)
        // sorted, so that the order does not depend on the profile
        else -> issn.items.entries.sortedBy { it.key.toString() }.forEach { (format, value) ->
            value.string?.let { text("issn", it, "publication-format" to format.toString()) }
        }
    }
    journal?.get("publisher").localizedText().main(this@journalMeta)?.let { publisher ->
        element("publisher") { text("publisher-name", publisher) }
    }
}

private fun JatsContext.articleMeta(): XmlElement = XmlElement("article-meta").apply {
    val descriptor = pkg.descriptor
    text("article-id", descriptor.id, "pub-id-type" to "publisher-id")
    descriptor.meta["doi"].string?.let { text("article-id", it, "pub-id-type" to "doi") }
    element("title-group") {
        text("article-title", descriptor.title.main(this@articleMeta) ?: descriptor.id)
    }

    // affiliations are numbered in the order of the first contributor that names them
    val affiliations = descriptor.contributors.flatMap { it.affiliations }.distinctBy { it.key() }
    if (descriptor.contributors.isNotEmpty()) element("contrib-group") {
        descriptor.contributors.forEach { contributor(this@articleMeta, it, affiliations) }
    }
    affiliations.forEachIndexed { index, affiliation -> affiliation(this@articleMeta, index, affiliation) }

    publicationDate(this@articleMeta)
    descriptor.license?.let { license ->
        element("permissions") {
            element("license") { text("ali:license_ref", "https://spdx.org/licenses/$license.html") }
        }
    }
    descriptor.abstract.main(this@articleMeta)?.let { abstract ->
        element("abstract") { text("p", abstract) }
    }
    descriptor.plainSummary.main(this@articleMeta)?.let { summary ->
        element("abstract", "abstract-type" to "plain-language-summary") { text("p", summary) }
    }
    descriptor.keywords.main(this@articleMeta)?.let { keywords ->
        element("kwd-group") { keywords.forEach { text("kwd", it) } }
    }
    fundingGroup()?.let { children += it }
}

/** Affiliations with the same names and ROR are one affiliation. */
private fun Affiliation.key(): Pair<Map<String, String>?, String?> = name?.values to ror

private fun XmlElement.affiliation(context: JatsContext, index: Int, affiliation: Affiliation) {
    element("aff", "id" to "aff-${index + 1}") {
        element("institution-wrap") {
            affiliation.ror?.let { text("institution-id", it, "institution-id-type" to "ror") }
            affiliation.name.main(context)?.let { text("institution", it) }
        }
    }
}

/** A name as the manifest writes it: `Family, Given` is split; any other form is kept as one string. */
private fun XmlElement.personName(name: String) {
    val parts = name.split(',', limit = 2).map { it.trim() }
    if (parts.size == 2 && parts.all { it.isNotEmpty() }) element("name") {
        text("surname", parts[0])
        text("given-names", parts[1])
    } else text("string-name", name)
}

private fun XmlElement.contributor(context: JatsContext, contributor: Contributor, affiliations: List<Affiliation>) {
    element("contrib", "contrib-type" to "author", "corresp" to "yes".takeIf { contributor.corresponding }) {
        contributor.orcid?.let { orcid ->
            val url = if (orcid.startsWith("http")) orcid else "https://orcid.org/$orcid"
            text("contrib-id", url, "contrib-id-type" to "orcid")
        }
        personName(contributor.name.main(context).orEmpty())
        contributor.roles.forEach { role ->
            val term = CREDIT_ROLES[role]
            if (term == null) text("role", role) else text(
                "role", term,
                "vocab" to "CRediT", "vocab-identifier" to CREDIT,
                "vocab-term" to term, "vocab-term-identifier" to "${CREDIT}contributor-roles/$role/",
            )
        }
        contributor.email?.let { text("email", it) }
        contributor.affiliations.forEach { affiliation ->
            val index = affiliations.indexOfFirst { it.key() == affiliation.key() }
            element("xref", "ref-type" to "aff", "rid" to "aff-${index + 1}")
        }
    }
}

/** The manifest `date` as the publication date; without it, the date is marked as not available. */
private fun XmlElement.publicationDate(context: JatsContext): Unit = with(context) {
    val text = pkg.descriptor.meta["date"].string
    val date = text?.let {
        try {
            LocalDate.parse(it)
        } catch (e: DateTimeParseException) {
            diagnostics += Diagnostic(
                "jats.metadata", Severity.WARNING, "The manifest date '$it' is not a date; the article has no date.",
                null, hint = "Write the date as `YYYY-MM-DD`.",
            )
            null
        }
    }
    if (date == null) element("pub-date-not-available")
    else element("pub-date", "publication-format" to "electronic", "date-type" to "pub", "iso-8601-date" to date.toString()) {
        text("day", "%02d".format(date.dayOfMonth))
        text("month", "%02d".format(date.monthValue))
        text("year", date.year.toString())
    }
}
