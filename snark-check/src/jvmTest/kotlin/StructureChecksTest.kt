package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Label
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.ReferenceUse
import space.kscience.snark.html.document.Severity
import java.awt.image.BufferedImage
import java.nio.file.Path
import javax.imageio.ImageIO
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// LLM generated code: tests of the structure checks (R0-07 T3)
class StructureChecksTest {

    // every check has a good case next to a bad one; only the bad ones may be reported
    private val body = """
        <figure id="fig-a"><img src="figures/a.png" alt="Plot"><img src="figures/generated/d1.svg" alt="Drawn"></figure>
        <figure id="fig-b"><img src="figures/small.png" alt="Tiny"><img src="figures/missing.png" alt="Lost"></figure>
        <table id="tab-c"><tr><td>1</td></tr></table>
        <p id="eq-d">Unreferenced equations are fine. <img src="figures/a.png"></p>
        <p><img src="https://example.org/remote.png" alt="Remote"> <a href="data/table.csv">data</a>
        <a href="./data/">directory</a> <a href="docs/missing.pdf#page=2">missing</a> <a href="../outside.txt">out</a>
        <a href="#fig-a">anchor</a> <a href="https://example.org">site</a> <a href="mailto:a@example.org">mail</a></p>
    """.trimIndent()

    private val labels = listOf(
        Label("fig-a", "figure", "1", "intro"), Label("fig-b", "figure", "2", "intro"),
        Label("tab-c", "table", "1", "results"), Label("eq-d", "equation", "1", "results"),
    )

    private val diagnostics = listOf(
        Diagnostic("ref.unknown", Severity.WARNING, "Unknown label 'x'.", Location("intro"), hint = "Define it."),
        Diagnostic("template.error", Severity.ERROR, "Template error.", Location("results")),
        Diagnostic("math.render", Severity.WARNING, "Bad formula.", Location("results"), hint = "Fix the TeX."),
        Diagnostic("diagram.orphan", Severity.INFO, "Unused file.", null, hint = "Delete it."),
        // belongs to the references group
        Diagnostic("cite.unused", Severity.WARNING, "Unused source.", null, hint = "Cite it."),
    )

    @Test
    fun structureProblemsAreReported(@TempDir root: Path) = runBlocking<Unit> {
        val context = checkContext(
            root, "id: structure-2026",
            profile = "id: demo-journal\nversion: 1\nchecks:\n  \"structure.images\": { minWidth: 100 }\n",
            files = { pkg ->
                pkg.resolve("figures").createDirectories()
                ImageIO.write(BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB), "png", pkg.resolve("figures/a.png").toFile())
                ImageIO.write(BufferedImage(10, 10, BufferedImage.TYPE_INT_RGB), "png", pkg.resolve("figures/small.png").toFile())
                pkg.resolve("data").createDirectories().resolve("table.csv").writeText("a,b\n")
                // two files with the same data name `sections.intro`
                pkg.resolve("sections").createDirectories().resolve("intro.md").writeText("Intro")
                pkg.resolve("sections/intro.html").writeText("<p>Intro</p>")
            },
            document = document(body, labels, listOf(ReferenceUse("fig-a", "intro")), diagnostics),
        )
        // a diagram drawn while the package was rendered, after it was read, is a file of the package too
        root.resolve("package/figures/generated").createDirectories().resolve("d1.svg").writeText("<svg/>")
        val results = runChecks(context, structureChecks).results
        assertTrue(results.all { !it.diagnostic.hint.isNullOrBlank() })

        assertEquals(
            listOf(
                "names.collision ERROR sections.intro: The files 'sections/intro.html', 'sections/intro.md' have the same name 'sections.intro'; only 'sections/intro.html' is read.",
                "structure.images ERROR intro: The image 'figures/missing.png' is not a file of the package.",
                "structure.images WARNING intro: The image 'figures/small.png' is 10×10 pixels, smaller than the journal requires (100×any).",
                "structure.images WARNING results: The image 'figures/a.png' has no text alternative.",
                "structure.labels ERROR results: Template error.",
                "structure.labels WARNING intro: Unknown label 'x'.",
                "structure.links.internal ERROR results: The link '../outside.txt' does not lead to a file of the package.",
                "structure.links.internal ERROR results: The link 'docs/missing.pdf#page=2' does not lead to a file of the package.",
                "structure.math INFO null: Unused file.",
                "structure.math WARNING results: Bad formula.",
                "structure.unreferenced WARNING intro: The figure 'fig-b' is not referred to in the text.",
                "structure.unreferenced WARNING results: The table 'tab-c' is not referred to in the text.",
            ),
            results.map { "${it.check} ${it.diagnostic.severity} ${it.diagnostic.location?.fragment}: ${it.diagnostic.message}" }.sorted(),
        )
    }

    @Test
    fun linksOfThePackageArePaths() {
        assertEquals("figures/a b.png", packagePath("./figures/a%20b.png?v=1#x"))
        assertEquals("a.txt", packagePath("dir/../a.txt"))
        listOf("#top", "https://x.org/a", "mailto:a@b.c", "//cdn.org/a.js", "data:image/png;base64,AA").forEach {
            assertNull(packagePath(it), it)
        }
    }
}
