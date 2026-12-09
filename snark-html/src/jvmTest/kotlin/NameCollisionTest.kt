package space.kscience.snark.html

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.data.get
import space.kscience.dataforge.meta.get
import space.kscience.dataforge.meta.string
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals

class NameCollisionTest {

    @Test
    fun filesWithTheSameNameAreReported(@TempDir root: Path) = runBlocking {
        root.resolve("intro.md").writeText("Intro")
        root.resolve("intro.html").writeText("<p>Intro</p>")
        root.resolve("x.md").writeText("Text of x")
        root.resolve("x").createDirectories().resolve("index.md").writeText("Index of x")

        val collisions = mutableListOf<NameCollision>()
        val data = Context { plugin(SnarkHtml) }.request(SnarkHtml).parseDirectory(root) { collisions += it }

        // the files of each collision, by data name; the first one is kept
        assertEquals(
            listOf("intro" to listOf("intro.html", "intro.md"), "x" to listOf("x.md", "index.md")),
            collisions.map { collision -> collision.name.toString() to collision.files.map { Path.of(it).name } }
                .sortedBy { it.first },
        )
        // the file name and the content type are separate keys
        val meta = data["intro"]!!.meta
        assertEquals("intro.html", meta[SnarkHtml.FILE_NAME_KEY].string)
        assertEquals("text/html", meta[SnarkHtml.CONTENT_TYPE_KEY].string)
    }
}
