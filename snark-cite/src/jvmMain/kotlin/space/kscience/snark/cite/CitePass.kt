package space.kscience.snark.cite

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import space.kscience.dataforge.data.await
import space.kscience.dataforge.io.toByteArray
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.html.document.BibliographyEntry
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.DocumentPass
import space.kscience.snark.html.document.Label
import space.kscience.snark.html.document.LabelIndex
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.ReferenceUse
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.Severity
import java.nio.file.Path

/**
 * Fills the citation markers of a rendered document and builds its reference list.
 *
 * The markers written by `${cite()}` are collected in document order and formatted by the [engine]; each becomes a
 * link to its entry. `${bibliography()}` becomes the list: an entry has the id `ref-<key>`, a link for its DOI and
 * links back to its citations. The entries are added to [ResolvedDocument.bibliography] and, with the counter
 * `reference`, to the labels of the document.
 *
 * A document without citation markers is returned as it is.
 *
 * The pass is configured by the metadata of the document ([ResolvedDocument.meta]), which for a package holds its
 * manifest and its journal profile:
 * - `bibliography` — the bibliography file (BibTeX or CSL-JSON) among the files of the document directory;
 * - `citation.style` — the CSL style file, relative to the profile directory in [PROFILE_ROOT_KEY]; its locale
 *   file lies next to it, see [CiteEngine.format];
 * - `citation.locale` — the language of the terms of the list, for example `ru-RU`; `en-US` if absent.
 */
public class CitePass(
    private val engine: CiteEngine = CiteprocEngine(),
    override val order: Int = ORDER,
) : DocumentPass {

    private fun diagnostic(code: String, severity: Severity, message: String, fragment: String?, line: Int? = null, hint: String? = null) =
        Diagnostic(code, severity, message, fragment?.let { Location(it, line) }, hint)

    override suspend fun apply(document: ResolvedDocument): ResolvedDocument {
        val body = Jsoup.parseBodyFragment(document.bodyHtml)
        body.outputSettings().prettyPrint(false)
        val markers = body.select("span.${CiteFunctions.CITE_CLASS}[${CiteFunctions.KEYS_ATTRIBUTE}]")
        val listMarkers = body.select("section.${CiteFunctions.BIBLIOGRAPHY_CLASS}")
        if (markers.isEmpty() && listMarkers.isEmpty()) return document

        val diagnostics = mutableListOf<Diagnostic>()
        fun failed() = document.copy(diagnostics = document.diagnostics + diagnostics)

        if (document.labels.byCounter(REFERENCE_COUNTER).isNotEmpty()) {
            diagnostics += diagnostic(
                "cite.mixed", Severity.ERROR,
                "The document has both a hand-written reference list (labels of the counter `reference`) and citations.",
                markers.firstOrNull()?.attr(CiteFunctions.FRAGMENT_ATTRIBUTE),
                hint = "Use either \${label(\"reference\", …)} with \${ref()} or \${cite()} with a bibliography file.",
            )
            return failed()
        }

        val firstFragment = markers.firstOrNull()?.attr(CiteFunctions.FRAGMENT_ATTRIBUTE)
        // the bibliography is a file of the document, named in its metadata
        val sourceName = document.meta["bibliography"].string
        val sourceText = sourceName?.let { document.assets[it] }?.await()?.toByteArray()?.decodeToString()
        if (sourceName == null || sourceText == null) {
            diagnostics += diagnostic(
                "cite.source.missing", Severity.ERROR,
                if (sourceName == null) "The document cites sources but names no bibliography file."
                else "The bibliography file '$sourceName' is not among the files of the document.",
                firstFragment, hint = "Name the file in the manifest: `bibliography: references.bib`.",
            )
            return failed()
        }
        val items = try {
            readBibliography(sourceName, sourceText).items()
        } catch (e: BibliographyParseException) {
            diagnostics += diagnostic("cite.source.parse", Severity.ERROR, e.message ?: e.toString(), sourceName, e.line)
            return failed()
        }
        val styleFile = document.meta["citation.style"].string?.let { relative ->
            (document.meta[PROFILE_ROOT_KEY].string?.let { Path.of(it) } ?: Path.of("")).resolve(relative)
        }
        if (styleFile == null) {
            diagnostics += diagnostic(
                "cite.style", Severity.ERROR, "The document cites sources but no citation style is given.",
                firstFragment, hint = "A journal profile names the style in `citation.style`.",
            )
            return failed()
        }
        val language = document.meta["citation.locale"].string ?: "en-US"

        // clusters in document order; unknown keys are reported with the fragment and left out
        val clusters = markers.map { marker ->
            val fragment = marker.attr(CiteFunctions.FRAGMENT_ATTRIBUTE)
            val keys = marker.attr(CiteFunctions.KEYS_ATTRIBUTE).split(" ").filter { it.isNotEmpty() }
            keys.filter { it !in items }.forEach { key ->
                diagnostics += diagnostic(
                    "cite.key.unknown", Severity.ERROR, "Citation of an unknown source '$key'.", fragment,
                    hint = "Add the source to '$sourceName' or correct the key.",
                )
            }
            marker to CitationCluster(keys.filter { it in items }, marker.attr(CiteFunctions.LOCATOR_ATTRIBUTE).ifEmpty { null })
        }
        val known = clusters.filter { it.second.keys.isNotEmpty() }

        val result = try {
            engine.format(items, known.map { it.second }, styleFile, language)
        } catch (e: CiteStyleException) {
            diagnostics += diagnostic("cite.style", Severity.ERROR, e.message ?: e.toString(), null)
            return failed()
        }

        // citations: one element per cluster, a target of the links back from the list
        val backReferences = mutableMapOf<String, MutableList<String>>()
        val occurrences = mutableMapOf<String, Int>()
        val texts = known.map { it.first }.zip(result.citations).toMap()
        // a citation is also a reference to the entry, like ${ref()} to a label
        val uses = clusters.flatMap { (marker, cluster) ->
            cluster.keys.map { ReferenceUse(referenceId(it), marker.attr(CiteFunctions.FRAGMENT_ATTRIBUTE)) }
        }
        clusters.forEach { (marker, cluster) ->
            marker.removeAttr(CiteFunctions.FRAGMENT_ATTRIBUTE)
            val text = texts[marker]
            if (text == null) {
                marker.html("[??]")
            } else {
                val first = cluster.keys.first()
                val id = "cite-$first-${occurrences.merge(first, 1, Int::plus)}"
                marker.attr("id", id)
                marker.html("<a class=\"snark-cite-ref\" href=\"#${referenceId(first)}\">$text</a>")
                cluster.keys.forEach { backReferences.getOrPut(it) { mutableListOf() } += id }
            }
        }

        // the list: at the marker, or at the end of the document if there is no marker
        val list = Element("ol")
        result.entries.forEach { entry ->
            val item = list.appendElement("li").attr("id", referenceId(entry.key))
                .attr("data-snark-counter", REFERENCE_COUNTER)
                .attr("data-snark-number", (entry.number ?: (result.entries.indexOf(entry) + 1)).toString())
            item.appendElement("span").addClass("snark-bib-entry").html(entry.html)
            // a DOI link unless the style has already printed the DOI, as the MDPI style does for journal articles
            entry.item["DOI"]?.takeUnless { item.text().contains(it, ignoreCase = true) }?.let { doi ->
                val url = "https://doi.org/$doi"
                item.appendText(" ").appendElement("a").addClass("snark-doi").attr("href", url).text(url)
            }
            val back = item.appendText(" ").appendElement("span").addClass("snark-backrefs")
            backReferences[entry.key].orEmpty().forEach { back.appendElement("a").attr("href", "#$it").text("↑") }
        }
        val section = listMarkers.firstOrNull() ?: run {
            if (result.entries.isNotEmpty()) diagnostics += diagnostic(
                "cite.bibliography.missing", Severity.WARNING,
                "The document has citations but no place for the reference list; the list is added at the end.",
                null, hint = "Put \${bibliography()} where the list must be.",
            )
            body.body().appendElement("section").addClass(CiteFunctions.BIBLIOGRAPHY_CLASS)
        }
        // the entries belong to the fragment that holds the list
        val listFragment = section.attr(CiteFunctions.FRAGMENT_ATTRIBUTE).ifEmpty { sourceName }
        body.select("section.${CiteFunctions.BIBLIOGRAPHY_CLASS}").forEach { it.removeAttr(CiteFunctions.FRAGMENT_ATTRIBUTE) }
        section.appendChild(list)
        // the marker of the list is written inside a paragraph, which the parser splits around the section
        listOfNotNull(section.previousElementSibling(), section.nextElementSibling())
            .filter { it.normalName() == "p" && it.childNodeSize() == 0 }.forEach { it.remove() }
        listMarkers.drop(1).forEach { it.remove() }

        val cited = result.entries.map { it.key }.toSet()
        items.keys.filterNot { it in cited }.forEach { key ->
            diagnostics += diagnostic(
                "cite.unused", Severity.INFO, "Source '$key' is not cited; it is not in the reference list.", sourceName
            )
        }

        val entries = result.entries.mapIndexed { index, entry ->
            BibliographyEntry(entry.key, entry.number, entry.html, entry.item.json) to
                    Label(referenceId(entry.key), REFERENCE_COUNTER, (entry.number ?: (index + 1)).toString(), listFragment)
        }
        return document.copy(
            bodyHtml = body.body().html(),
            labels = LabelIndex(document.labels.labels + entries.associate { it.second.key to it.second }),
            references = document.references + uses,
            diagnostics = document.diagnostics + diagnostics,
            bibliography = entries.map { it.first },
        )
    }

    public companion object {
        /** Citations are filled before math and other passes that read the final text. */
        public const val ORDER: Int = 100

        public const val REFERENCE_COUNTER: String = "reference"

        /** Metadata key with the directory of the journal profile; `citation.style` is relative to it. */
        public const val PROFILE_ROOT_KEY: String = "profileRoot"

        /** Element id and label key of the entry of the source [key]. */
        public fun referenceId(key: String): String = "ref-$key"
    }
}
