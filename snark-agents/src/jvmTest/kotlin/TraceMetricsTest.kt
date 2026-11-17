package space.kscience.snark.agents

import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals

// LLM generated code: the metrics of three saved traces (R0-11 T9)
class TraceMetricsTest {

    @Test
    fun threeSavedTracesGiveTheirKnownMetrics() {
        fun metrics(name: String) = TraceMetrics.of(Path("src/jvmTest/resources/traces/$name.jsonl"))

        // every claim is anchored and rests on a call, a node, or claims that do
        assertEquals(
            TraceMetrics(1, 6, 3, 3, 1.0, 3, 1.0, 10_000, 0, emptyMap()),
            metrics("closed"),
        )
        // of five claims four are anchored; only the one on a successful check is closed: a model call, no
        // evidence, a claim citing itself and a failed build do not close
        assertEquals(
            TraceMetrics(1, 10, 5, 4, 0.8, 1, 0.2, 90_000, 1, mapOf("human_action" to 1)),
            metrics("partial"),
        )
        // commands of a person: no claims and no output, so no shares and no time to result
        assertEquals(
            TraceMetrics(1, 2, 0, 0, null, 0, null, null, 2, mapOf("tool_call" to 2)),
            metrics("commands"),
        )
    }
}
