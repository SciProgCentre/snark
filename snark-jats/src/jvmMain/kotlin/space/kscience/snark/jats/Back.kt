package space.kscience.snark.jats

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.boolean
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.stringList
import space.kscience.snark.html.document.BibliographyEntry
import space.kscience.snark.pkg.Artifact
import space.kscience.snark.pkg.localizedText
import java.util.Collections
import java.util.IdentityHashMap

// LLM generated code: the JATS back matter: reference list, declarations and artifacts (R0-09 T6)

private const val BIBLIOGRAPHY_CLASS = "snark-bibliography"
private const val REFERENCE_COUNTER = "reference"

/** `publication-type` of a JATS citation by the CSL type; other types are `other`. */
private val PUBLICATION_TYPES = mapOf(
    "article-journal" to "journal", "book" to "book", "chapter" to "book", "paper-conference" to "confproc",
    "webpage" to "web", "software" to "software", "dataset" to "data",
)

/** CSL types whose title is the title of the whole work: the `source` of the citation. */
private val WHOLE_WORKS = setOf("book", "software", "dataset", "report", "thesis", "manuscript")

/** The title of the data availability section by the package language; English for other languages. */
private val DATA_AVAILABILITY_TITLES = mapOf("en" to "Data and code availability", "ru" to "Доступность данных и кода")

private val PAGE_RANGE = Regex("""^\s*([^\-–—]+?)\s*[-–—]+\s*(.+?)\s*$""")
private val YEAR = Regex("""\d{4}""")
private val DOI_PREFIX = Regex("""^(?i)(doi:|https?://(dx\.)?doi\.org/)""")

/**
 * The reference lists of the body, written to `back` instead: `section.snark-bibliography` of `snark-cite`, or, for
 * a document without it, the lists with the items of the `reference` counter.
 */
internal fun JatsContext.findReferenceLists(): Set<Element> {
    val lists = Collections.newSetFromMap(IdentityHashMap<Element, Boolean>())
    lists += document.body.select("section.$BIBLIOGRAPHY_CLASS")
    if (document.bibliography.isEmpty()) manualReferences().forEach { (_, item) ->
        item.parent()?.takeIf { it.normalName() in setOf("ol", "ul") }?.let { lists += it }
    }
    return lists
}

/** Labels of the `reference` counter that number an `li`, in document order: a reference list written by hand. */
private fun JatsContext.manualReferences(): List<Pair<space.kscience.snark.html.document.Label, Element>> =
    document.labels.labels.values.filter { it.counter == REFERENCE_COUNTER }
        .mapNotNull { label -> document.ownerOf(label)?.takeIf { it.normalName() == "li" }?.let { label to it } }
        .sortedBy { document.body.allElements.indexOf(it.second) }

/**
 * The heading of the reference list: the heading right before the top-level element that holds the first list,
 * if that element has no other text. It is the `title` of the `ref-list`, not a section of the body.
 */
internal fun JatsContext.findReferenceHeading(): Element? {
    val list = referenceLists.firstOrNull() ?: return null
    val top = (listOf(list) + list.parents()).lastOrNull { it.parent() === document.body } ?: return null
    val rest = top.clone().apply { select("section.$BIBLIOGRAPHY_CLASS, ol, ul").remove() }.text()
    val heading = top.previousElementSibling()
    return heading?.takeIf { it.normalName().matches(Regex("h[1-6]")) && rest.isBlank() }
}

internal fun JatsContext.back(): XmlElement? {
    val back = XmlElement("back")
    referenceList()?.let { back.children += it }
    val declarations = pkg.descriptor.declarations ?: Meta.EMPTY
    declarationText(declarations["conflicts"])?.let { text ->
        back.element("fn-group") { element("fn", "fn-type" to "coi-statement") { text("p", text) } }
    }
    dataAvailability(declarations)?.let { back.children += it }
    declarations["ai"]?.let { ai ->
        val statement = declarationText(ai["statement"]) ?: declarationText(ai.takeIf { it.items.isEmpty() })
        val tools = ai["tools"].stringList.orEmpty().filter { it.isNotBlank() }
        if (statement != null || (ai["used"].boolean == true && tools.isNotEmpty())) {
            back.element("notes", "notes-type" to "ai-statement") {
                statement?.let { text("p", it) }
                if (tools.isNotEmpty()) element("list", "list-type" to "bullet") {
                    tools.forEach { tool -> element("list-item") { text("p", tool) } }
                }
            }
        }
    }
    return back.takeIf { it.children.isNotEmpty() }
}

/** The funding statement of the manifest, for `article-meta`. */
internal fun JatsContext.fundingGroup(): XmlElement? =
    declarationText(pkg.descriptor.declarations?.get("funding"))?.let { text ->
        XmlElement("funding-group").apply { text("funding-statement", text) }
    }

/** A declaration in the main language of the package: a text or a text per language. */
private fun JatsContext.declarationText(meta: Meta?): String? =
    meta.localizedText()?.resolve(language)?.takeIf { it.isNotBlank() }

/** The `ref-list` with its heading: entries of `snark-cite` with their CSL data, or the items of a list by hand. */
private fun JatsContext.referenceList(): XmlElement? {
    val refs = if (document.bibliography.isNotEmpty()) document.bibliography.map { reference(it) }
    else manualReferences().map { (label, item) ->
        XmlElement("ref", listOf("id" to label.key)).apply {
            text("label", label.number)
            val text = item.clone().apply { select("a.$LABEL_CLASS").remove() }.text().trim()
            text("mixed-citation", text)
        }
    }
    if (refs.isEmpty()) return null
    val heading = referenceHeading
    val label = heading?.selectFirst("a.$LABEL_CLASS[id]")?.let { document.labels[it.id()] }
    return XmlElement("ref-list", listOfNotNull(label?.let { "id" to it.key })).apply {
        label?.let { text("label", it.number) }
        heading?.let { h -> paragraph(h.childNodes().filterNot { it is Element && it.hasClass(LABEL_CLASS) }, this, "title") }
        children += refs
    }
}

private fun JatsContext.reference(entry: BibliographyEntry): XmlElement {
    val key = "ref-${entry.key}"
    return XmlElement("ref", listOf("id" to key)).apply {
        (entry.number?.toString() ?: document.labels[key]?.number)?.let { text("label", it) }
        text("mixed-citation", Jsoup.parseBodyFragment(entry.html).body().text())
        children += elementCitation(entry.item)
    }
}

private fun JsonObject.string(name: String): String? =
    (get(name) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }

/** An `element-citation` from the CSL-JSON [item]. */
internal fun elementCitation(item: JsonObject): XmlElement {
    val type = item.string("type")
    return XmlElement("element-citation", listOf("publication-type" to (PUBLICATION_TYPES[type] ?: "other"))).apply {
        listOf("author", "editor").forEach { role ->
            val names = (item[role] as? JsonArray).orEmpty().filterIsInstance<JsonObject>()
            if (names.isNotEmpty()) element("person-group", "person-group-type" to role) {
                names.forEach { name -> personName(name) }
            }
        }
        val title = item.string("title")
        val container = item.string("container-title")
        if (title != null && (type in WHOLE_WORKS || container == null)) text("source", title) else {
            title?.let { text(if (type == "chapter") "chapter-title" else "article-title", it) }
            container?.let { text("source", it) }
        }
        year(item["issued"])?.let { text("year", it) }
        item.string("volume")?.let { text("volume", it) }
        item.string("issue")?.let { text("issue", it) }
        item.string("page")?.let { page ->
            val range = PAGE_RANGE.find(page)
            if (range == null) text("fpage", page) else {
                text("fpage", range.groupValues[1])
                text("lpage", range.groupValues[2])
            }
        }
        item.string("publisher-place")?.let { text("publisher-loc", it) }
        item.string("publisher")?.let { text("publisher-name", it) }
        item.string("DOI")?.let { text("pub-id", it.replace(DOI_PREFIX, ""), "pub-id-type" to "doi") }
        item.string("URL")?.let { url -> text("ext-link", url, "ext-link-type" to "uri", "xlink:href" to url) }
    }
}

private fun XmlElement.personName(name: JsonObject) {
    val family = name.string("family")
    if (family == null) {
        name.string("literal")?.let { text("string-name", it) }
        return
    }
    element("name") {
        text("surname", family)
        name.string("given")?.let { text("given-names", it) }
    }
}

/** The year of a CSL date: the first `date-parts` item, or four digits of its literal form. */
private fun year(date: JsonElement?): String? {
    val obj = date as? JsonObject ?: return null
    ((obj["date-parts"] as? JsonArray)?.firstOrNull() as? JsonArray)?.firstOrNull()?.let { part ->
        (part as? JsonPrimitive)?.contentOrNull?.let { return it }
    }
    return (obj.string("literal") ?: obj.string("raw"))?.let { YEAR.find(it)?.value }
}

/**
 * `sec sec-type="data-availability"`: the data and code availability statements and the artifacts of the package
 * as references to data and software.
 */
private fun JatsContext.dataAvailability(declarations: Meta): XmlElement? {
    val statements = listOf("dataAvailability", "codeAvailability").mapNotNull { declarationText(declarations[it]) }
    val artifacts = pkg.descriptor.artifacts.filter { !it.ref.isNullOrBlank() }
    if (statements.isEmpty() && artifacts.isEmpty()) return null
    return XmlElement("sec", listOf("sec-type" to "data-availability")).apply {
        // JATS requires a title of a section
        text("title", DATA_AVAILABILITY_TITLES[language] ?: DATA_AVAILABILITY_TITLES.getValue("en"))
        statements.forEach { text("p", it) }
        if (artifacts.isNotEmpty()) element("ref-list") {
            artifacts.forEachIndexed { index, artifact -> children += artifactReference(index, artifact) }
        }
    }
}

private fun artifactReference(index: Int, artifact: Artifact): XmlElement =
    XmlElement("ref", listOf("id" to "artifact-${index + 1}")).apply {
        val type = when (artifact.kind) {
            "code" -> "software"
            "data" -> "data"
            else -> "other"
        }
        element("element-citation", "publication-type" to type) {
            artifact.description?.takeIf { it.isNotBlank() }?.let { text("data-title", it) }
            val ref = artifact.ref!!.trim()
            if (DOI_PREFIX.containsMatchIn(ref) || ref.startsWith("10.")) {
                text("pub-id", ref.replace(DOI_PREFIX, ""), "pub-id-type" to "doi")
            } else if (ref.startsWith("swh:")) {
                text("pub-id", ref, "pub-id-type" to "swh")
            } else {
                text("ext-link", ref, "ext-link-type" to "uri", "xlink:href" to ref)
            }
        }
    }
