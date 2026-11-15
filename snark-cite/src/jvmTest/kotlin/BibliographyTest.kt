package space.kscience.snark.cite

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class BibliographyTest {

    private fun CslItem.authors(): List<String> = json["author"]!!.jsonArray.map { it.jsonObject }
        .map { "${it["family"]!!.jsonPrimitive.content} ${it["given"]!!.jsonPrimitive.content}" }

    private fun CslItem.year(): String =
        json["issued"]!!.jsonObject["date-parts"]!!.jsonArray.first().jsonArray.first().jsonPrimitive.content

    @Test
    fun bibtexAndCslJsonGiveTheSameItems(@TempDir directory: Path) {
        val bib = directory.resolve("references.bib").apply {
            writeText(
                """
                @article{ivanov2020,
                  author   = {Иванов, Иван Иванович and Петров, Пётр Петрович and Сидорова, А. С.},
                  title    = {Методы воспроизводимых вычислений},
                  journal  = {Программирование},
                  year     = {2020},
                  volume   = {46},
                  pages    = {15--27},
                  doi      = {10.1000/example.2020},
                  language = {ru}
                }

                @book{knuth1997,
                  author    = {Knuth, Donald E.},
                  title     = {The Art of Computer Programming},
                  pages     = {05003},
                  publisher = {Addison-Wesley},
                  year      = {1997},
                  langid    = {english}
                }
                """.trimIndent()
            )
        }
        val json = directory.resolve("references.json").apply {
            writeText(
                """
                [
                  {"id": "ivanov2020", "type": "article-journal", "language": "ru",
                   "title": "Методы воспроизводимых вычислений", "container-title": "Программирование",
                   "author": [{"family": "Иванов", "given": "Иван Иванович"}, {"family": "Петров", "given": "Пётр Петрович"},
                              {"family": "Сидорова", "given": "А. С."}],
                   "issued": {"date-parts": [[2020]]}, "volume": "46", "page": "15-27", "DOI": "10.1000/example.2020"},
                  {"id": "knuth1997", "type": "book", "language": "en", "title": "The Art of Computer Programming",
                   "author": [{"family": "Knuth", "given": "Donald E."}], "publisher": "Addison-Wesley",
                   "page": "05003", "issued": {"date-parts": [[1997]]}}
                ]
                """.trimIndent()
            )
        }

        listOf(bib, json).forEach { file ->
            val items = readBibliography(file).items()
            // the order of the file is kept
            assertEquals(listOf("ivanov2020", "knuth1997"), items.keys.toList(), "$file")

            val article = items.getValue("ivanov2020")
            assertEquals("article-journal", article["type"])
            // Cyrillic text, several authors, DOI and the language of the source
            assertEquals("Методы воспроизводимых вычислений", article["title"])
            assertEquals("Программирование", article["container-title"])
            assertEquals(listOf("Иванов Иван Иванович", "Петров Пётр Петрович", "Сидорова А. С."), article.authors())
            assertEquals("10.1000/example.2020", article["DOI"])
            assertEquals("ru", article["language"])
            assertEquals("2020", article.year())
            assertEquals("46", article["volume"])

            val book = items.getValue("knuth1997")
            assertEquals("book", book["type"])
            assertEquals("en", book["language"])
            assertEquals(listOf("Knuth Donald E."), book.authors())
            assertNull(book["DOI"])
            // an article number keeps its leading zero
            assertEquals("05003", book["page"])
        }
    }

    @Test
    fun brokenFilesNameTheFileAndTheLine(@TempDir directory: Path) {
        fun failure(name: String, text: String): BibliographyParseException {
            val file = directory.resolve(name).apply { writeText(text) }
            return assertFailsWith<BibliographyParseException> { readBibliography(file) }
                .also { assertContains(it.message!!, file.toString()) }
        }
        // the second entry, which starts at line 5, is not closed
        assertEquals(5, failure("broken.bib", listOf("@book{a,", "  title = {A}", "}", "", "@book{b,", "  title = {B").joinToString("\n")).line)
        // a field without a value in line 3
        assertEquals(3, failure("field.bib", listOf("@book{a,", "  title = {A},", "  year = ,", "}").joinToString("\n")).line)
        failure("broken.json", "[{\"id\": ")
        assertContains(failure("object.json", "{\"a\": 1}").message!!, "array")
        assertContains(failure("no-id.json", "[{\"type\": \"book\"}]").message!!, "`id`")
        assertContains(failure("references.txt", "text").message!!, "`.bib`")
    }
}
