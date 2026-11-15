package space.kscience.snark.cite

import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.copyTo
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CiteEngineTest {
    // the style and the locale of the example journal profile: small files of this project
    private val csl = Path.of("../examples/profiles/snark-journal-se/csl")
    private val style = csl.resolve("snark-numeric.csl")

    private fun items(directory: Path): Map<String, CslItem> = readBibliography(
        directory.resolve("references.bib").apply {
            writeText(
                """
                @article{peng2011,
                  author = {Peng, Roger D.}, title = {Reproducible research in computational science},
                  journal = {Science}, year = {2011}, volume = {334}, pages = {1226--1227},
                  doi = {10.1126/science.1213847}
                }
                @article{ivanov2020,
                  author = {Иванов, Иван Иванович and Сидорова, Анна-Мария}, title = {Методы воспроизводимых вычислений},
                  journal = {Программирование}, year = {2020}, volume = {46}, pages = {15--27}
                }
                @book{knuth2007,
                  author = {Кнут, Д. Э.}, title = {Искусство программирования}, publisher = {Вильямс},
                  address = {М.}, year = {2007}
                }
                @misc{unused2000, title = {Not cited}, year = {2000}}
                """.trimIndent()
            )
        }
    ).items()

    @Test
    fun numericStyleNumbersSourcesByFirstMention(@TempDir directory: Path) {
        val result = CiteprocEngine().format(
            items(directory),
            listOf(
                CitationCluster(listOf("ivanov2020")),
                CitationCluster(listOf("peng2011", "ivanov2020")),
                CitationCluster(listOf("knuth2007"), locator = "с. 12"),
                CitationCluster(listOf("peng2011")),
            ),
            style, "ru-RU"
        )

        // a number is given at the first mention and kept; a cluster is sorted; a locator follows the number
        assertEquals(listOf("[1]", "[1, 2]", "[3, с. 12]", "[2]"), result.citations)
        // the list has the cited sources only, in the order of their numbers
        assertEquals(listOf("ivanov2020" to 1, "peng2011" to 2, "knuth2007" to 3), result.entries.map { it.key to it.number })
        assertEquals(
            listOf(
                // Cyrillic given names are shortened like Latin ones
                "Иванов И. И., Сидорова А.-М. Методы воспроизводимых вычислений // Программирование. 2020. Т. 46. С. 15–27.",
                "Peng R. D. Reproducible research in computational science // Science. 2011. Т. 334. С. 1226–1227.",
                "Кнут Д. Э. Искусство программирования. М.: Вильямс, 2007.",
            ),
            result.entries.map { it.html.replace("&ndash;", "–") }
        )
        assertEquals("10.1126/science.1213847", result.entries[1].item["DOI"])
    }

    @Test
    fun listFollowsTheOrderOfTheStyleAndProblemsAreNamed(@TempDir directory: Path) {
        val items = items(directory)
        val clusters = listOf(CitationCluster(listOf("peng2011")), CitationCluster(listOf("ivanov2020", "knuth2007")))

        // a style that sorts the list by title: entries and their keys follow the style, not the mentions
        val sorted = directory.resolve("sorted.csl")
        sorted.writeText(
            style.readText().replace(
                "<bibliography second-field-align=\"flush\">",
                "<bibliography second-field-align=\"flush\"><sort><key variable=\"title\"/></sort>"
            )
        )
        csl.resolve("locales-ru-RU.xml").copyTo(directory.resolve("locales-ru-RU.xml"))
        val result = CiteprocEngine().format(items, clusters, sorted, "ru-RU")
        assertEquals(listOf("peng2011", "knuth2007", "ivanov2020"), result.entries.map { it.key })
        result.entries.forEach { assertContains(it.html, it.item["title"]!!) }

        // an unknown key, a missing style and a missing locale file are named
        val engine = CiteprocEngine()
        assertContains(
            assertFailsWith<CiteStyleException> {
                engine.format(items, listOf(CitationCluster(listOf("missing2020"))), style, "ru-RU")
            }.message!!, "missing2020"
        )
        assertFailsWith<CiteStyleException> { engine.format(items, clusters, directory.resolve("no.csl"), "ru-RU") }
        assertContains(
            assertFailsWith<CiteStyleException> { engine.format(items, clusters, style, "de-DE") }.message!!,
            "locales-de-DE.xml"
        )
    }
}
