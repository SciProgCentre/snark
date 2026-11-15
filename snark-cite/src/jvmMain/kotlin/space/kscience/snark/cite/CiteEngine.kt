package space.kscience.snark.cite

import de.undercouch.citeproc.CSL
import de.undercouch.citeproc.ListItemDataProvider
import de.undercouch.citeproc.LocaleProvider
import de.undercouch.citeproc.csl.CSLCitation
import de.undercouch.citeproc.csl.CSLCitationItemBuilder
import de.undercouch.citeproc.csl.CSLItemData
import de.undercouch.citeproc.helper.json.JsonLexer
import de.undercouch.citeproc.helper.json.JsonParser
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.StringReader
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

/**
 * Sources cited at one place of the text: `[1, 3]`.
 *
 * @param keys keys of the sources
 * @param locator the place in the source as free text (`с. 12`), shown after the first key: `[3, с. 12]`
 */
public data class CitationCluster(val keys: List<String>, val locator: String? = null)

/**
 * An entry of the reference list.
 *
 * @param number number of the entry for a numeric style, from 1; null for other styles
 * @param html the formatted entry without its number
 * @param item structured data of the source, for other formats and checks
 */
public data class FormattedEntry(
    val key: String,
    val number: Int?,
    val html: String,
    val item: CslItem,
)

/**
 * @param citations the in-text form of each cluster, in the order of the clusters: `[3]`, `[1, 3]`
 * @param entries the reference list in the order of the style; only cited sources are listed
 */
public class CiteResult(public val citations: List<String>, public val entries: List<FormattedEntry>)

/** A style or its locale can't be used, or a cluster cites an unknown source. */
public class CiteStyleException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/** Formats citations and the reference list by a CSL style. */
public interface CiteEngine {
    /**
     * @param items sources by key
     * @param citations clusters of keys in document order; every key must be in [items]
     * @param style the CSL style file. Its locale is the file `locales-<locale>.xml` in the same directory
     * @param locale language of the terms of the list, for example `ru-RU`
     * @throws CiteStyleException if the style or the locale file can't be read, or a key is unknown
     */
    public fun format(
        items: Map<String, CslItem>,
        citations: List<CitationCluster>,
        style: Path,
        locale: String,
    ): CiteResult
}

/**
 * [CiteEngine] on citeproc-java.
 *
 * Given names in Cyrillic are shortened to initials before formatting if the style uses initials
 * (`initialize-with`): the processor does it only for names in Latin letters.
 */
public class CiteprocEngine : CiteEngine {

    override fun format(
        items: Map<String, CslItem>,
        citations: List<CitationCluster>,
        style: Path,
        locale: String,
    ): CiteResult {
        val unknown = citations.flatMap { it.keys }.filter { it !in items }.distinct()
        if (unknown.isNotEmpty()) throw CiteStyleException("Unknown sources are cited: ${unknown.joinToString()}.")
        if (!style.exists()) throw CiteStyleException("No citation style file '$style'.")
        val styleText = style.readText()
        val initialSuffix = initializeRegex.find(styleText)?.groupValues?.get(1)

        // only cited sources are given to the processor: the list has no other entries
        val cited = citations.flatMap { it.keys }.distinct()
        val data = cited.map { key ->
            val json = items.getValue(key).json.let { if (initialSuffix == null) it else it.withInitials(initialSuffix) }
            CSLItemData.fromJson(JsonParser(JsonLexer(StringReader(json.toString()))).parseObject())
        }
        val locales = LocaleProvider { language ->
            val file = style.resolveSibling("locales-$language.xml")
            if (!file.exists()) throw CiteStyleException(
                "No locale file '$file' for the citation style '${style.fileName}': put the CSL locale `$language` " +
                        "next to the style."
            )
            file.readText()
        }

        try {
            val processor = CSL(ListItemDataProvider(data), locales, null, styleText, locale)
            processor.setOutputFormat("html")
            val texts = arrayOfNulls<String>(citations.size)
            citations.forEach { cluster ->
                val clusterItems = cluster.keys.mapIndexed { index, key ->
                    // the locator is free text ("с. 12"): the processor parses a CSL locator and drops a label it does
                    // not know, so the text is given as a suffix of the item
                    CSLCitationItemBuilder(key).apply { if (index == 0) cluster.locator?.let { suffix(", $it") } }.build()
                }
                // a new cluster may change earlier ones (disambiguation): every returned text is taken by its index
                processor.makeCitation(CSLCitation(*clusterItems.toTypedArray())).forEach { texts[it.index] = it.text }
            }
            val numeric = numericRegex.containsMatchIn(styleText)
            // entries are in the order of the style, the same as the registered items of the processor
            val order = processor.registeredItems.map { it.id }
            val entries = processor.makeBibliography().entries.mapIndexed { index, entry ->
                val key = order[index]
                FormattedEntry(key, if (numeric) index + 1 else null, entryText(entry), items.getValue(key))
            }
            return CiteResult(texts.map { it ?: "" }, entries)
        } catch (e: CiteStyleException) {
            throw e
        } catch (e: Exception) {
            throw CiteStyleException("Citation style '$style' can't be applied: ${e.message}", e)
        }
    }

    private companion object {
        val initializeRegex = Regex("""initialize-with="([^"]*)"""")
        val numericRegex = Regex("""citation-format="numeric"""")
        val inlineRegex = Regex("""<div class="csl-right-inline">(.*?)</div>""", RegexOption.DOT_MATCHES_ALL)
        val entryRegex = Regex("""<div class="csl-entry">(.*)</div>""", RegexOption.DOT_MATCHES_ALL)
        val cyrillic = Regex("""\p{IsCyrillic}""")

        /** The entry without the number block of a numeric style and without the wrapping `div`. */
        fun entryText(html: String): String =
            (inlineRegex.find(html) ?: entryRegex.find(html))?.groupValues?.get(1)?.trim() ?: html.trim()

        /** `Иван Иванович` to `И. И.`, `Жан-Поль` to `Ж.-П.`; [suffix] is what the style puts after an initial. */
        fun initials(given: String, suffix: String): String = given.trim().split(Regex("""\s+""")).joinToString("") { word ->
            word.split("-").joinToString("-") { part ->
                if (part.isEmpty()) "" else part.first().uppercase() + suffix.trimEnd()
            } + suffix.takeLastWhile { it == ' ' }
        }.trim()

        /** Shortens Cyrillic given names in every list of names of the item. */
        fun JsonObject.withInitials(suffix: String): JsonObject = JsonObject(mapValues { (_, value) ->
            if (value !is JsonArray) value else JsonArray(value.map { name: JsonElement ->
                val given = ((name as? JsonObject)?.get("given") as? JsonPrimitive)?.content
                if (name is JsonObject && given != null && cyrillic.containsMatchIn(given)) {
                    JsonObject(name + ("given" to JsonPrimitive(initials(given, suffix))))
                } else name
            })
        })
    }
}
