package space.kscience.snark.pkg

import space.kscience.dataforge.meta.*
import space.kscience.dataforge.names.asName

/**
 * An organisation of a [Contributor].
 */
public class Affiliation : Scheme() {
    /** Name of the organisation. */
    public val name: LocalizedText? get() = meta["name"].localizedText()

    /** ROR identifier as a URL. */
    public var ror: String? by string()

    public companion object : SchemeSpec<Affiliation>(::Affiliation)
}

/**
 * An author or another contributor of the publication.
 */
public class Contributor : Scheme() {
    public val name: LocalizedText
        get() = meta["name"].localizedText() ?: error("Contributor name is required")

    /** ORCID identifier; its absence is not an error. */
    public var orcid: String? by string()

    public var email: String? by string()

    public var corresponding: Boolean by boolean(false)

    /** CRediT roles. */
    public val roles: List<String> get() = meta["roles"].stringList ?: emptyList()

    private val declaredAffiliations: List<Affiliation> by listOfScheme(Affiliation, "affiliations".asName())

    /**
     * Affiliations of the contributor. A document descriptor of the old form has a single `affiliation` string,
     * which is read as one affiliation.
     */
    public val affiliations: List<Affiliation>
        get() = declaredAffiliations.ifEmpty {
            listOfNotNull(meta["affiliation"]?.let { old -> Affiliation.read(Meta { "name" put old }) })
        }

    /** SPIN code of the Russian Science Citation Index. */
    public var spin: String? by string()

    public companion object : SchemeSpec<Contributor>(::Contributor)
}

/**
 * Code or data of the publication, referenced immutably: by a commit hash or a DOI.
 */
public class Artifact : Scheme() {
    /** `code`, `data` or `other`. */
    public var kind: String? by string()

    public var ref: String? by string()

    public var license: String? by string()

    public var description: String? by string()

    public companion object : SchemeSpec<Artifact>(::Artifact)
}

/**
 * The publication view of a package manifest (`document.yaml`). It reads the same metadata as the document
 * descriptor of `snark-documents`; keys it does not know are ignored.
 *
 * Only [id] is required here. Which other fields are required is defined by the journal profile.
 */
public class PackageDescriptor : Scheme() {
    /** Package identifier, unique within the journal. Reading it fails if it is absent. */
    public var id: String by string { error("Package id is required: add `id` to the manifest") }

    /** Number of the submitted version, starting with 1. */
    public var version: Int by int(1)

    /** SPDX license identifier. */
    public var license: String? by string()

    /** Journal profile identifier. */
    public var profile: String? by string()

    /** Main language of the publication. */
    public var language: String? by string()

    /** Article type from the journal profile. */
    public var type: String? by string()

    public val title: LocalizedText? get() = meta["title"].localizedText()

    public val abstract: LocalizedText? get() = meta["abstract"].localizedText()

    public val keywords: Localized<List<String>>? get() = meta["keywords"].localizedStrings()

    /** Summary for non-specialists. */
    public val plainSummary: LocalizedText? get() = meta["plainSummary"].localizedText()

    private val declaredContributors: List<Contributor> by listOfScheme(Contributor, "contributors".asName())

    private val authors: List<Contributor> by listOfScheme(Contributor, "authors".asName())

    /** Contributors; if `contributors` is absent, the `authors` of the document descriptor are used. */
    public val contributors: List<Contributor>
        get() = declaredContributors.ifEmpty { authors }

    /** True if both `contributors` and `authors` are given; `contributors` win. */
    public val hasAuthorsAndContributors: Boolean
        get() = declaredContributors.isNotEmpty() && authors.isNotEmpty()

    public val artifacts: List<Artifact> by listOfScheme(Artifact)

    /** Declarations: `ai`, `conflicts`, `funding`, `dataAvailability`, `codeAvailability`. */
    public var declarations: Meta? by node()

    /** Bibliography file, relative to the package directory. */
    public var bibliography: String? by string()

    /** Fields of the Russian Science Citation Index: `udc`, `edn`. */
    public var rinc: Meta? by node()

    /** Link to the previous version: `hash`, `reason`. */
    public var previous: Meta? by node()

    public companion object : SchemeSpec<PackageDescriptor>(::PackageDescriptor)
}
