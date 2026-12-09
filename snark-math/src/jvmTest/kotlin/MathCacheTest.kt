package space.kscience.snark.math

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.isRegularFile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class MathCacheTest {

    /** Fails on `\bad`, records every batch. */
    private class StubRenderer(override val id: String) : MathRenderer {
        val batches = ArrayList<List<MathSource>>()

        override suspend fun render(sources: List<MathSource>): List<MathResult> {
            batches += sources
            return sources.map {
                if (it.tex == "\\bad") MathResult.Failed("unknown command") else MathResult.Ok("<mi>${it.tex}</mi>")
            }
        }
    }

    @Test
    fun cachedFormulasAreNotRenderedAgain(@TempDir directory: Path) = runBlocking<Unit> {
        val lookups = ArrayList<Boolean>()
        val cache = MathCache.of(directory) { hit -> lookups += hit }
        val x = MathSource("x", display = false)
        val displayX = MathSource("x", display = true)
        val bad = MathSource("\\bad", display = false)
        val sources = listOf(x, bad, x, displayX)
        val expected = listOf(
            MathResult.Ok("<mi>x</mi>"),
            MathResult.Failed("unknown command"),
            MathResult.Ok("<mi>x</mi>"),
            MathResult.Ok("<mi>x</mi>")
        )

        val first = StubRenderer("stub-1")
        assertEquals(expected, first.render(sources, cache))
        // one batch, a repeated formula once
        assertEquals(listOf(listOf(x, bad, displayX)), first.batches)
        assertTrue(directory.resolve(".snark/cache/math/${MathCache.key("stub-1", x)}.mml").isRegularFile())
        assertNotEquals(MathCache.key("stub-1", x), MathCache.key("stub-1", displayX))
        // each distinct formula is looked up once: three misses
        assertEquals(listOf(false, false, false), lookups)
        lookups.clear()

        // the same renderer: only the failed formula is rendered again
        val second = StubRenderer("stub-1")
        assertEquals(expected, second.render(sources, cache))
        assertEquals(listOf(listOf(bad)), second.batches)
        assertEquals(listOf(true, false, true), lookups)

        // another version of the renderer does not use the results of the first one
        val other = StubRenderer("stub-2")
        other.render(listOf(x), cache)
        assertEquals(listOf(listOf(x)), other.batches)
    }
}
