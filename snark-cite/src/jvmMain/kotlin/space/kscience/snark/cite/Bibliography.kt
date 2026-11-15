package space.kscience.snark.cite

import de.undercouch.citeproc.bibtex.BibTeXConverter
import de.undercouch.citeproc.helper.json.StringJsonBuilderFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import org.jbibtex.BibTeXEntry
import org.jbibtex.BibTeXParser
import org.jbibtex.Key
import org.jbibtex.ParseException
import org.jbibtex.TokenMgrException
import java.io.StringReader
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.readText

/**
 * A source of a reference list as a CSL-JSON item.
 *
 * @param key the key the text cites the source by; equal to `id` of [json]
 * @param json the item: `type`, `title`, `author`, `issued`, `DOI`, `language` and other CSL variables
 */
public class CslItem(public val key: String, public val json: JsonObject) {
    /** A variable of the item given as a string or a number, for example `title`, `DOI`, `language`, `volume`. */
    public operator fun get(variable: String): String? = (json[variable] as? JsonPrimitive)?.content

    override fun equals(other: Any?): Boolean = other is CslItem && other.key == key && other.json == json
    override fun hashCode(): Int = json.hashCode()
    override fun toString(): String = json.toString()
}

/** The sources an author keeps for a document. */
public interface BibliographySource {
    /** Sources by key, in the order of the file. */
    public fun items(): Map<String, CslItem>
}

/**
 * A bibliography file can't be read. The message names the file and, where the parser knows it, the line.
 *
 * @param line line of the problem in the file, from 1; null if unknown
 */
public class BibliographyParseException(message: String, public val line: Int? = null, cause: Throwable? = null) :
    RuntimeException(message, cause)

private class ListBibliographySource(private val items: Map<String, CslItem>) : BibliographySource {
    override fun items(): Map<String, CslItem> = items
}

private val lineRegex = Regex("""line (\d+)""")

// BibLaTeX names of languages (`langid`) to language codes
private val languageCodes = mapOf(
    "russian" to "ru", "english" to "en", "american" to "en", "british" to "en", "german" to "de", "ngerman" to "de",
    "french" to "fr", "spanish" to "es", "italian" to "it", "ukrainian" to "uk",
)

private fun BibTeXEntry.plainField(name: String): String? = getField(Key(name))?.toUserString()?.trim()?.ifEmpty { null }

private fun readBibTeX(path: String, text: String): Map<String, CslItem> {
    val database = try {
        BibTeXParser().parse(StringReader(text))
    } catch (e: ParseException) {
        // the parser knows the place of an unexpected token; at the end of the file the entry that is not closed
        // is the last one
        val line = e.currentToken?.next?.beginLine
            ?: text.lines().indexOfLast { it.trimStart().startsWith("@") }.takeIf { it >= 0 }?.plus(1)
        throw BibliographyParseException(
            "Bibliography file '$path' can't be parsed" + (line?.let { " at line $it" } ?: "") +
                    ": ${e.message?.lineSequence()?.firstOrNull()}",
            line, e
        )
    } catch (e: TokenMgrException) {
        val line = e.message?.let { lineRegex.find(it) }?.groupValues?.get(1)?.toIntOrNull()
        throw BibliographyParseException("Bibliography file '$path' can't be parsed: ${e.message}", line, e)
    }
    val converter = BibTeXConverter()
    val json = StringJsonBuilderFactory()
    return database.entries.values.associate { entry ->
        val item = Json.parseToJsonElement(converter.toItemData(entry).toJson(json.createJsonBuilder()) as String).jsonObject
        // the language of a source is `language` or the BibLaTeX `langid`; a language name becomes its code
        val language = (entry.plainField("language") ?: entry.plainField("langid"))
            ?.let { languageCodes[it.lowercase()] ?: it }
        val withLanguage = if (language == null) item else JsonObject(item + ("language" to JsonPrimitive(language)))
        // an article number given as `pages` is not a number: the converter drops its leading zeros (`05003`)
        val articleNumber = entry.plainField("pages")?.takeIf { it.startsWith("0") && it.all(Char::isLetterOrDigit) }
        val fixed = if (articleNumber == null) withLanguage else JsonObject(withLanguage + ("page" to JsonPrimitive(articleNumber)))
        entry.key.value to CslItem(entry.key.value, fixed)
    }
}

private fun readCslJson(path: String, text: String): Map<String, CslItem> {
    val root: JsonElement = try {
        Json.parseToJsonElement(text)
    } catch (e: Exception) {
        throw BibliographyParseException("Bibliography file '$path' is not valid JSON: ${e.message}", cause = e)
    }
    // a list of items, as reference managers export it, or an object with the list in `items`
    val items = root as? JsonArray ?: (root as? JsonObject)?.get("items") as? JsonArray
    ?: throw BibliographyParseException("Bibliography file '$path' must be a JSON array of CSL items.")
    return items.mapIndexed { index, element ->
        val item = element as? JsonObject
        val key = (item?.get("id") as? JsonPrimitive)?.content?.ifEmpty { null }
            ?: throw BibliographyParseException("Bibliography file '$path': item ${index + 1} has no `id`.")
        key to CslItem(key, item)
    }.toMap()
}

/**
 * Reads a bibliography from the [text] of a file: BibTeX (`.bib`) or CSL-JSON (`.json`), chosen by the extension
 * of [name].
 *
 * @param name name or path of the file; it is used in messages
 * @throws BibliographyParseException if the file has another extension or can't be parsed
 */
public fun readBibliography(name: String, text: String): BibliographySource = ListBibliographySource(
    when (name.substringAfterLast('.', "").lowercase()) {
        "bib" -> readBibTeX(name, text)
        "json" -> readCslJson(name, text)
        else -> throw BibliographyParseException(
            "Bibliography file '$name' has an unknown format: `.bib` (BibTeX) or `.json` (CSL-JSON) is expected."
        )
    }
)

/**
 * Reads a bibliography file: BibTeX (`.bib`) or CSL-JSON (`.json`), chosen by the extension. Files are UTF-8.
 *
 * @throws BibliographyParseException if the file has another extension or can't be parsed
 */
public fun readBibliography(path: Path): BibliographySource = readBibliography(
    path.toString(),
    // an unknown format is reported before the file is read
    if (path.extension.lowercase() in setOf("bib", "json")) path.readText() else ""
)
