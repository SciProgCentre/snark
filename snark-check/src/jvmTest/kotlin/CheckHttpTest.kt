package space.kscience.snark.check

import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the response cache and of title similarity (R0-07 T6)
class CheckHttpTest {

    @Test
    fun definiteAnswersAreCachedWithTheirDate(@TempDir directory: Path) = runBlocking<Unit> {
        var today = "2026-11-01"
        val calls = mutableListOf<String>()
        val network = CheckHttp { url ->
            calls += url
            CheckHttpResponse(if (url.endsWith("/busy")) 503 else 200, "body of $url", today)
        }
        val http = CachedCheckHttp(network, directory, maxAgeDays = 30) { today }

        assertEquals(CheckHttpResponse(200, "body of https://a.org/x", "2026-11-01"), http.get("https://a.org/x"))
        today = "2026-11-20"
        // served from the cache with the date it was received; HEAD is cached apart from GET
        assertEquals("2026-11-01", http.get("https://a.org/x").date)
        http.head("https://a.org/x")
        // an answer that may change is not kept
        http.get("https://a.org/busy")
        http.get("https://a.org/busy")
        assertEquals(listOf("https://a.org/x", "https://a.org/x", "https://a.org/busy", "https://a.org/busy"), calls)

        // an old answer is requested again
        today = "2026-12-15"
        assertEquals("2026-12-15", http.get("https://a.org/x").date)
    }

    /** Pairs of a reference title and a record title: the same work in other spelling, then other works. */
    private val same = listOf(
        "Ten Simple Rules for Reproducible Computational Research" to "Ten simple rules for reproducible computational research.",
        "The FAIR Guiding Principles for scientific data management and stewardship" to
                "The FAIR guiding principles for scientific data management and stewardship",
        "Deep learning" to "Deep Learning.",
        "A <i>de novo</i> assembly of the genome" to "A de novo assembly of the genome",
        "Économie et société" to "Economie et societe",
        "Software Heritage: Why and How to Preserve Software Source Code" to
                "Software heritage — why and how to preserve software source code",
        "1,500 scientists lift the lid on reproducibility" to "1500 scientists lift the lid on reproducibility",
        "Ленивые деревья контента" to "Ленивые деревья контента.",
        "Attention is all you need" to "Attention Is All You Need",
        "Reproducibility of computational workflows is automated using continuous analysis" to
                "Reproducibilty of computational workflows is automated using continous analysis",
    )

    private val other = listOf(
        "Deep learning" to "Deep reinforcement learning",
        "Ten Simple Rules for Reproducible Computational Research" to "Ten Simple Rules for Writing Research Papers",
        "Attention is all you need" to "Attention is not explanation",
        "A survey of graph neural networks" to "A survey of large language models",
        "Lazy evaluation in functional languages" to "Garbage collection in functional languages",
        "The FAIR Guiding Principles for scientific data management and stewardship" to
                "The TRUST Principles for digital repositories",
        "Ленивые деревья контента" to "Ленивые вычисления в Haskell",
        "Nature" to "Science",
        "Climate change 2021: the physical science basis" to "Climate change 2022: impacts, adaptation and vulnerability",
        "Retraction note" to "Correction to: Retraction note",
    )

    @Test
    fun titlesOfTheSameWorkMatch() {
        val threshold = CiteMetadataMatchCheck.DEFAULT_MIN_SIMILARITY
        same.forEach { (a, b) -> assertTrue(titleSimilarity(a, b) >= threshold, "$a / $b: ${titleSimilarity(a, b)}") }
        other.forEach { (a, b) -> assertTrue(titleSimilarity(a, b) < threshold, "$a / $b: ${titleSimilarity(a, b)}") }
    }
}
