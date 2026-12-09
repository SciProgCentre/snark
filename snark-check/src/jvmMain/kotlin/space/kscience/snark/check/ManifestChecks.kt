package space.kscience.snark.check

import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.Value
import space.kscience.dataforge.meta.ValueType
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.getIndexed
import space.kscience.dataforge.meta.int
import space.kscience.dataforge.meta.string
import space.kscience.dataforge.names.Name
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity
import space.kscience.snark.pkg.Localized
import java.util.Locale

// LLM generated code: the manifest checks of R0-07 T2

/** Problems of the manifest are located in the manifest, the data item `document`. */
internal val manifestLocation = Location("document")

internal fun manifestProblem(code: String, severity: Severity, message: String, hint: String) =
    Diagnostic(code, severity, message, manifestLocation, hint)

/** A value that is not null, blank or an empty list, or a node that has one. */
internal fun Meta.hasContent(): Boolean = value.hasContent() || items.values.any { it.hasContent() }

private fun Value?.hasContent(): Boolean = when (this?.type) {
    null, ValueType.NULL -> false
    ValueType.LIST -> list.any { it.hasContent() }
    else -> string.isNotBlank()
}

/**
 * `manifest.required`: the manifest fills every path of `required` in the journal profile. A list of nodes, such
 * as `contributors`, is kept as indexed items and counts if one of them has content.
 */
public object ManifestRequiredCheck : PackageCheck {
    override val id: String = "manifest.required"
    override val group: String = "manifest"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val meta = context.pkg.descriptor.meta
        return context.profile.requiredPaths.filterNot { path: Name ->
            meta[path]?.hasContent() == true || meta.getIndexed(path).values.any { it.hasContent() }
        }.map { path ->
            manifestProblem(
                id, Severity.ERROR, "The manifest has no '$path', which the journal requires.",
                "Fill `$path` in document.yaml: journal '${context.profile.id}' requires it.",
            )
        }
    }
}

/**
 * `manifest.format`: the license is an SPDX expression, ORCID identifiers have a valid check digit, ROR identifiers,
 * e-mail addresses and languages (`language` and the languages of localized texts) are well formed.
 */
public object ManifestFormatCheck : PackageCheck {
    override val id: String = "manifest.format"
    override val group: String = "manifest"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> = buildList {
        val descriptor = context.pkg.descriptor
        fun problem(message: String, hint: String) = add(manifestProblem(id, Severity.ERROR, message, hint))

        descriptor.license?.let { license ->
            if (!Spdx.isValid(license)) problem(
                "The license '$license' is not an SPDX license expression.",
                "Use an identifier from https://spdx.org/licenses/, for example `CC-BY-4.0`.",
            )
        }
        descriptor.contributors.forEachIndexed { index, contributor ->
            val who = "contributor ${index + 1}"
            contributor.orcid?.let { orcid ->
                if (!isValidOrcid(orcid)) problem(
                    "The ORCID '$orcid' of $who is not valid.",
                    "Write the ORCID as `0000-0002-1825-0097` or `https://orcid.org/0000-0002-1825-0097` and check its digits.",
                )
            }
            contributor.email?.let { email ->
                if (!EMAIL.matches(email)) problem(
                    "The e-mail '$email' of $who is not valid.",
                    "Write the address as `name@example.org`.",
                )
            }
            contributor.affiliations.forEach { affiliation ->
                affiliation.ror?.let { ror ->
                    if (!ROR.matches(ror)) problem(
                        "The ROR identifier '$ror' of an affiliation of $who is not valid.",
                        "Write the ROR identifier as `https://ror.org/05dxps055`.",
                    )
                }
            }
        }
        val languages = listOfNotNull(descriptor.language?.let { "language" to it }) +
                listOf("title" to descriptor.title, "abstract" to descriptor.abstract, "keywords" to descriptor.keywords)
                    .flatMap { (field, text) -> text.languages().map { field to it } }
        languages.forEach { (field, language) ->
            if (!isValidLanguage(language)) problem(
                "The language '$language' of '$field' is not a language tag.",
                "Use a BCP 47 language tag such as `ru` or `en`.",
            )
        }
    }

    private fun Localized<*>?.languages(): List<String> =
        this?.values?.keys?.filter { it != Localized.NO_LANGUAGE } ?: emptyList()

    private val EMAIL = Regex("""[^@\s]+@[^@\s]+\.[^@\s]+""")

    /** `0` and six characters of Crockford base 32, then two digits of the check sum. */
    private val ROR = Regex("""(https://ror\.org/)?0[0-9a-hjkmnp-tv-z]{6}[0-9]{2}""")

    private val ORCID = Regex("""(https://orcid\.org/)?(\d{4}-\d{4}-\d{4}-\d{3}[\dX])""")

    /** The ORCID form and its check digit (ISO 7064 MOD 11-2). */
    internal fun isValidOrcid(orcid: String): Boolean {
        val digits = ORCID.matchEntire(orcid)?.groupValues?.get(2)?.replace("-", "") ?: return false
        val total = digits.dropLast(1).fold(0) { sum, digit -> (sum + digit.digitToInt()) * 2 }
        val result = (12 - total % 11) % 11
        return digits.last() == if (result == 10) 'X' else result.digitToChar()
    }

    private fun isValidLanguage(tag: String): Boolean {
        val locale = Locale.forLanguageTag(tag)
        return locale.toLanguageTag().equals(tag, ignoreCase = true) && locale.language in Locale.getISOLanguages()
    }
}

/**
 * SPDX license expressions: identifiers of the SPDX License List (bundled, see `spdx.txt`), `LicenseRef-` and
 * `DocumentRef-` references, `+`, `AND`, `OR`, `WITH` and parentheses.
 */
internal object Spdx {
    private val lists: Pair<Set<String>, Set<String>> by lazy {
        val lines = Spdx::class.java.getResource("spdx.txt")!!.readText().lines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
        val separator = lines.indexOf("---")
        lines.take(separator).map { it.lowercase() }.toSet() to lines.drop(separator + 1).map { it.lowercase() }.toSet()
    }

    private val REFERENCE = Regex("""(DocumentRef-[A-Za-z0-9.-]+:)?LicenseRef-[A-Za-z0-9.-]+""")

    fun isValid(expression: String): Boolean {
        val tokens = expression.replace("(", " ( ").replace(")", " ) ").trim().split(Regex("""\s+"""))
        var depth = 0
        var expectLicense = true
        var afterWith = false
        for (token in tokens) {
            when {
                token == "(" -> if (expectLicense) depth++ else return false
                token == ")" -> if (!expectLicense && depth > 0) depth-- else return false
                token.uppercase() in setOf("AND", "OR") -> if (expectLicense) return false else expectLicense = true
                token.uppercase() == "WITH" -> if (expectLicense) return false else { expectLicense = true; afterWith = true }
                !expectLicense -> return false
                afterWith -> if (token.lowercase() in lists.second) { expectLicense = false; afterWith = false } else return false
                REFERENCE.matches(token) || token.removeSuffix("+").lowercase() in lists.first -> expectLicense = false
                else -> return false
            }
        }
        return !expectLicense && depth == 0
    }
}

/** `manifest.authors.alias`: the manifest has both `authors` and `contributors`. */
public object ManifestAuthorsAliasCheck : PackageCheck {
    override val id: String = "manifest.authors.alias"
    override val group: String = "manifest"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> =
        if (!context.pkg.descriptor.hasAuthorsAndContributors) emptyList() else listOf(
            manifestProblem(
                id, Severity.WARNING, "The manifest has both 'authors' and 'contributors'; 'contributors' are used.",
                "Keep the authors in `contributors` only.",
            )
        )
}

/** `manifest.abstract.length`: an abstract in each language has at most `maxWords` words (250 by default). */
public object ManifestAbstractLengthCheck : PackageCheck {
    override val id: String = "manifest.abstract.length"
    override val group: String = "manifest"
    override val network: Boolean = false

    public const val DEFAULT_MAX_WORDS: Int = 250

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val maxWords = config["maxWords"].int ?: DEFAULT_MAX_WORDS
        val abstract = context.pkg.descriptor.abstract ?: return emptyList()
        return abstract.values.mapNotNull { (language, text) ->
            val words = text.split(Regex("""\s+""")).count { it.isNotEmpty() }
            if (words <= maxWords) null else manifestProblem(
                id, Severity.WARNING,
                "The abstract" + (if (language.isEmpty()) "" else " in '$language'") + " has $words words, more than $maxWords.",
                "Shorten the abstract to $maxWords words.",
            )
        }
    }
}

/**
 * `manifest.keywords.count`: the keywords in each language number from `min` to `max` (WARNING). Without these
 * parameters in the profile the check reports nothing.
 */
public object ManifestKeywordsCountCheck : PackageCheck {
    override val id: String = "manifest.keywords.count"
    override val group: String = "manifest"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val min = config["min"].int
        val max = config["max"].int
        if (min == null && max == null) return emptyList()
        val keywords = context.pkg.descriptor.keywords ?: return emptyList()
        return keywords.values.mapNotNull { (language, list) ->
            val count = list.size
            if ((min == null || count >= min) && (max == null || count <= max)) null else manifestProblem(
                id, Severity.WARNING,
                "The keywords" + (if (language.isEmpty()) "" else " in '$language'") + " are $count, not from ${min ?: 0} to ${max ?: "any"}.",
                "Give from ${min ?: 0} to ${max ?: "any"} keywords.",
            )
        }
    }
}

/** The checks of the `manifest` group. */
public val manifestChecks: List<PackageCheck> = listOf(
    ManifestRequiredCheck, ManifestFormatCheck, ManifestAuthorsAliasCheck, ManifestAbstractLengthCheck,
    ManifestKeywordsCountCheck,
)
