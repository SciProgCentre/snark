package space.kscience.snark.jats

import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage
import java.io.StringWriter
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

// LLM generated code: the JATS writer skeleton of R0-09 T1

/**
 * @param graphicBase prefix of the `xlink:href` of graphics: where the files of the package are published
 * @param validate validate the written file with [validateJats] and return its diagnostics as well
 */
public class JatsOptions(
    public val graphicBase: String = "",
    public val validate: Boolean = true,
)

/** The JATS version written, the `dtd-version` of the article. */
public const val JATS_VERSION: String = "1.4"

/** Collects the diagnostics of one run of the writer. */
internal class JatsContext(
    val document: ResolvedDocument,
    val pkg: ResearchPackage,
    val profile: JournalProfile,
    val options: JatsOptions,
) {
    val diagnostics: MutableList<Diagnostic> = mutableListOf()

    /** The main language of the package; texts in other languages are translations. */
    val language: String? = pkg.descriptor.language

    /** The fragment of each element of the body, for the location of diagnostics. */
    val fragments: Map<org.jsoup.nodes.Element, String> by lazy { fragmentsOfElements() }

    /** Reference lists of the body; they are written to `back`. */
    val referenceLists: Set<org.jsoup.nodes.Element> by lazy { findReferenceLists() }

    /** The heading of the reference list, the `title` of `ref-list`; not a section of the body. */
    val referenceHeading: org.jsoup.nodes.Element? by lazy { findReferenceHeading() }

    /** The fragment for elements of a copy, which are not in [fragments]: the fragment of the copied object. */
    var fallbackFragment: String? = null
}

/** The article element and the diagnostics of writing it. */
internal fun jatsArticle(
    document: ResolvedDocument,
    pkg: ResearchPackage,
    profile: JournalProfile,
    options: JatsOptions,
): Pair<XmlElement, List<Diagnostic>> {
    val context = JatsContext(document, pkg, profile, options)
    val article = XmlElement(
        "article",
        listOfNotNull(
            pkg.descriptor.type?.let { "article-type" to it },
            "dtd-version" to JATS_VERSION,
            context.language?.let { "xml:lang" to it },
        ),
    )
    article.children += context.front()
    context.body()?.let { article.children += it }
    context.back()?.let { article.children += it }
    context.resolveReferences(article)
    return article to context.diagnostics.toList()
}

/** The JATS XML of the article as text; the same arguments give the same text. */
internal fun jatsXml(
    document: ResolvedDocument,
    pkg: ResearchPackage,
    profile: JournalProfile,
    options: JatsOptions = JatsOptions(),
): Pair<String, List<Diagnostic>> {
    val (article, diagnostics) = jatsArticle(document, pkg, profile, options)
    val text = StringWriter().also { writeXml(article, it) }.toString()
    return text to diagnostics
}

/**
 * Writes the article as JATS 1.4 XML (Journal Publishing tag set) to [target]: the front matter from the package
 * manifest and the journal profile, the body from the rendered [document], and the back matter from its reference
 * list and the declarations and artifacts of the manifest. The output is deterministic: attributes in a fixed order, an indent of two
 * spaces, UTF-8 and `\n` line ends.
 *
 * @return `jats.*` diagnostics: what could not be written or is missing for a valid article, and, with
 * [JatsOptions.validate], the problems found by [validateJats]
 */
public fun writeJats(
    document: ResolvedDocument,
    pkg: ResearchPackage,
    profile: JournalProfile,
    target: Path,
    options: JatsOptions = JatsOptions(),
): List<Diagnostic> {
    val (text, diagnostics) = jatsXml(document, pkg, profile, options)
    target.toAbsolutePath().parent?.createDirectories()
    target.writeText(text, Charsets.UTF_8)
    return if (options.validate) diagnostics + validateJats(target) else diagnostics
}
