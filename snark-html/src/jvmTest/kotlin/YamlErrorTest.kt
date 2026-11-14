package space.kscience.snark.html

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.await
import space.kscience.dataforge.data.get
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFailsWith

class YamlErrorTest {

    private val snark = Context { plugin(SnarkHtml) }.request(SnarkHtml)

    /** The message names the file and keeps the message of the YAML parser. */
    private fun assertNamesFile(error: DataParseException, file: String) {
        assertContains(error.message!!, file)
        assertContains(error.message!!, "Illegal token")
    }

    @Test
    fun frontMatterErrorNamesTheFile(@TempDir directory: Path) {
        directory.resolve("good.md").writeText("---\ntitle: Good\n---\nText")
        directory.resolve("page.md").writeText("---\ntitle: [a, b\nother: x\n---\nText")
        assertNamesFile(assertFailsWith<DataParseException> { snark.parseDirectory(directory) }, "page.md")
    }

    @Test
    fun yamlFileErrorNamesTheFile(@TempDir directory: Path) {
        directory.resolve("document.yaml").writeText("title: [a, b\nother: x\n")
        val data = snark.parseDirectory(directory)["document"]!!
        assertNamesFile(assertFailsWith<DataParseException> { runBlocking { data.await() } }, "document.yaml")
    }
}
