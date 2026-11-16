package space.kscience.snark.pdf

import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser
import space.kscience.dataforge.data.await
import space.kscience.dataforge.io.toByteArray
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import space.kscience.snark.pkg.Localized
import space.kscience.snark.pkg.stylesheets
import java.nio.file.Path
import java.util.Base64
import kotlin.io.path.createDirectories
import kotlin.io.path.extension
import kotlin.io.path.isRegularFile
import kotlin.io.path.readBytes
import kotlin.io.path.readText
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlinx.coroutines.runBlocking

// LLM generated code: the print HTML of R0-08 T2

/** The name of the print HTML in its directory. */
public const val PRINT_HTML: String = "print.html"

/** Labels of the title block by language; other languages use English. */
private val LABELS = mapOf(
    "ru" to mapOf(
        "abstract" to "Аннотация", "keywords" to "Ключевые слова", "license" to "Лицензия", "date" to "Дата",
        "doi" to "DOI будет присвоен при публикации",
    ),
    "en" to mapOf(
        "abstract" to "Abstract", "keywords" to "Keywords", "license" to "License", "date" to "Date",
        "doi" to "DOI is assigned on publication",
    ),
)

private fun label(language: String, key: String): String = (LABELS[language] ?: LABELS.getValue("en")).getValue(key)

private val EXTERNAL = Regex("""^(https?:)?//""", RegexOption.IGNORE_CASE)

private val MEDIA_TYPES = mapOf(
    "woff2" to "font/woff2", "woff" to "font/woff", "ttf" to "font/ttf", "otf" to "font/otf",
    "svg" to "image/svg+xml", "png" to "image/png", "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "gif" to "image/gif",
)

/**
 * A style sheet of the profile with the files it needs inside: a relative `@import` is inlined, a relative `url()`
 * (a font or an image) becomes a data URI, and resources of other sites are dropped, so printing needs no network.
 */
private fun inlineStylesheet(file: Path, visited: MutableSet<Path> = mutableSetOf()): String {
    if (!visited.add(file.toAbsolutePath().normalize()) || !file.isRegularFile()) return ""
    val imports = Regex("""@import\s+(?:url\(\s*)?["']?([^"')\s;]+)["']?\s*\)?[^;]*;""")
    val withImports = imports.replace(file.readText()) { match ->
        val target = match.groupValues[1]
        if (EXTERNAL.containsMatchIn(target)) "/* ${PRINT_HTML}: an external style sheet is not loaded */"
        else inlineStylesheet(file.resolveSibling(target), visited)
    }
    return Regex("""url\(\s*(["']?)([^"')]+)\1\s*\)""").replace(withImports) { match ->
        val target = match.groupValues[2].trim()
        when {
            target.startsWith("data:") || target.startsWith("#") -> match.value
            EXTERNAL.containsMatchIn(target) -> "none"
            else -> {
                val resource = file.resolveSibling(target.substringBefore('?').substringBefore('#'))
                val type = MEDIA_TYPES[resource.extension.lowercase()]
                if (type != null && resource.isRegularFile()) {
                    "url(\"data:$type;base64,${Base64.getEncoder().encodeToString(resource.readBytes())}\")"
                } else match.value
            }
        }
    }
}

/** Languages of the package texts: the package language first, then the others in alphabetical order. */
private fun languages(main: String?, vararg texts: Localized<*>?): List<String> {
    val all = texts.flatMap { it?.values?.keys.orEmpty() }.filter { it != Localized.NO_LANGUAGE }.toSortedSet()
    return listOfNotNull(main) + (all - setOfNotNull(main))
}

private fun Element.text(tag: String, className: String, text: String): Element =
    appendElement(tag).addClass(className).text(text)

/**
 * Writes a self-contained HTML file for printing into [directory] and returns its path: a title block from the
 * manifest (journal, titles, authors with affiliations, abstracts, keywords, license, DOI, date), the body of the
 * document, and the style sheets of the profile (`theme.stylesheets`, then `theme.print`) inside the page.
 *
 * Files of the document that the body shows (`figures/plot.png`) are copied next to the file under their relative
 * paths. Nothing is loaded from the network: scripts and frames are removed, an image of another site becomes a
 * link, and external style sheets and fonts are dropped. The same request gives the same files.
 */
public fun writePrintHtml(request: PdfRequest, directory: Path): Path {
    directory.createDirectories()
    val pkg = request.pkg.descriptor
    val profile = request.profile
    val main = pkg.language ?: "en"

    val page = Document.createShell("")
    page.outputSettings().prettyPrint(false)
    page.selectFirst("html")!!.attr("lang", main)
    val head = page.head()
    head.appendElement("meta").attr("charset", "utf-8")
    head.appendElement("title").text(pkg.title?.resolve(main) ?: pkg.id)
    val css = (profile.stylesheets + listOfNotNull(profile.meta["theme.print"].string)).joinToString("\n") { relative ->
        profile.root?.let { inlineStylesheet(it.resolve(relative)) }.orEmpty()
    }
    head.appendElement("style").appendChild(org.jsoup.nodes.DataNode(css))

    // the title block
    val block = page.body().appendElement("header").addClass("snark-title-block")
    profile.meta["journal.title"]?.let { journal ->
        (journal[main].string ?: journal.string)?.let { block.text("div", "snark-journal", it) }
    }
    languages(main, pkg.title).forEachIndexed { index, language ->
        pkg.title?.get(language)?.let { title ->
            block.appendElement(if (index == 0) "h1" else "p").addClass("snark-title").attr("lang", language).text(title)
        }
    }
    val affiliations = pkg.contributors.flatMap { contributor -> contributor.affiliations.mapNotNull { it.name?.resolve(main) } }.distinct()
    val authors = block.appendElement("p").addClass("snark-authors")
    pkg.contributors.forEachIndexed { index, contributor ->
        if (index > 0) authors.appendText(", ")
        authors.appendElement("span").addClass("snark-author").text(contributor.name.resolve(main).orEmpty())
        val marks = contributor.affiliations.mapNotNull { it.name?.resolve(main) }.map { affiliations.indexOf(it) + 1 }
        if (marks.isNotEmpty()) authors.appendElement("sup").text(marks.joinToString(","))
    }
    if (affiliations.isNotEmpty()) {
        val list = block.appendElement("ol").addClass("snark-affiliations")
        affiliations.forEach { list.appendElement("li").text(it) }
    }
    languages(main, pkg.abstract, pkg.keywords).forEach { language ->
        pkg.abstract?.get(language)?.let { abstract ->
            val paragraph = block.appendElement("p").addClass("snark-abstract").attr("lang", language)
            paragraph.appendElement("strong").text(label(language, "abstract") + ". ")
            paragraph.appendText(abstract)
        }
        pkg.keywords?.get(language)?.takeIf { it.isNotEmpty() }?.let { keywords ->
            val paragraph = block.appendElement("p").addClass("snark-keywords").attr("lang", language)
            paragraph.appendElement("strong").text(label(language, "keywords") + ": ")
            paragraph.appendText(keywords.joinToString(", "))
        }
    }
    val details = block.appendElement("p").addClass("snark-publication")
    listOfNotNull(
        pkg.license?.let { "snark-license" to "${label(main, "license")}: $it" },
        "snark-doi" to (pkg.meta["doi"].string?.let { "DOI: $it" } ?: label(main, "doi")),
        pkg.meta["date"].string?.let { "snark-date" to "${label(main, "date")}: $it" },
    ).forEachIndexed { index, (className, text) ->
        if (index > 0) details.appendText(" · ")
        details.text("span", className, text)
    }

    // the body, without anything that runs or loads from the network
    val article = page.body().appendElement("main").addClass("snark-article")
    val body = Parser.parseBodyFragment(request.document.bodyHtml, "").body()
    body.select("script, noscript, iframe, object, embed, link, base").remove()
    body.select("img[src]").forEach { image ->
        val src = image.attr("src")
        if (EXTERNAL.containsMatchIn(src)) {
            image.replaceWith(Element("a").addClass("snark-external-image").attr("href", src).text(image.attr("alt").ifBlank { src }))
        } else request.document.assets[src.substringBefore('?').substringBefore('#')]?.let { data ->
            val target = directory.resolve(src.substringBefore('?').substringBefore('#'))
            target.parent.createDirectories()
            target.writeBytes(runBlocking { data.await().toByteArray() })
        }
    }
    article.appendChildren(body.childNodesCopy())

    val file = directory.resolve(PRINT_HTML)
    file.writeText("<!DOCTYPE html>\n" + page.outerHtml() + "\n")
    return file
}
