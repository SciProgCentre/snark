package space.kscience.snark.agents

import kotlinx.serialization.Serializable
import java.nio.file.Path
import java.time.Instant

// LLM generated code: metrics of a trace (R0-11 T9, concept 10.6)

/**
 * Metrics of a trace: a slice of the event log, such as one agent run (`snark agent trace-report --json`,
 * `docs/schemas/snark-trace-report.schema.json`). A share is `null` when there is nothing to share, for example
 * no claims.
 *
 * @param events the number of events
 * @param claims the number of `claim` events
 * @param anchoredClaims claims with at least one anchor, a node of the package
 * @param provenanceCoverage `anchoredClaims / claims`
 * @param closedClaims claims whose evidence ends in nodes of the package or in results of operation calls
 * @param evidenceClosure `closedClaims / claims`
 * @param timeToResultMs from the first event to the first `output` event; `null` without an output
 * @param humanActions events of human actors
 * @param humanActionTypes those events by type
 */
@Serializable
public data class TraceMetrics(
    val schemaVersion: Int,
    val events: Int,
    val claims: Int,
    val anchoredClaims: Int,
    val provenanceCoverage: Double?,
    val closedClaims: Int,
    val evidenceClosure: Double?,
    val timeToResultMs: Long?,
    val humanActions: Int,
    val humanActionTypes: Map<String, Int>,
) {
    public companion object {
        public const val SCHEMA_VERSION: Int = 1

        /** The metrics of the trace in [file], a JSON Lines event log. */
        public fun of(file: Path): TraceMetrics = of(FileEventLog.read(file))

        /** The metrics of [events], in the order of the log. */
        public fun of(events: List<Event>): TraceMetrics {
            val bySeq = events.associateBy { it.seq }
            val claims = events.filter { it.type == Event.CLAIM }

            // a reference is closed when it is a node of the package or a successful operation call, or a claim
            // whose own evidence is closed; a cycle or a missing event is not closed
            fun closed(reference: String, seen: Set<Long>): Boolean {
                if (!reference.startsWith(Event.EVENT_REF)) return reference.startsWith("snark://")
                val seq = reference.removePrefix(Event.EVENT_REF).toLongOrNull() ?: return false
                if (seq in seen) return false
                val event = bySeq[seq] ?: return false
                return when (event.type) {
                    Event.TOOL_CALL -> event.outcome == Event.OK
                    Event.CLAIM -> closedClaim(event, seen + seq, ::closed)
                    else -> false
                }
            }

            val anchored = claims.count { !it.anchors.isNullOrEmpty() }
            val closedClaims = claims.count { closedClaim(it, setOf(it.seq), ::closed) }
            fun share(count: Int): Double? = if (claims.isEmpty()) null else count.toDouble() / claims.size

            val start = events.firstOrNull()?.let { runCatching { Instant.parse(it.time) }.getOrNull() }
            val result = events.firstOrNull { it.type == Event.OUTPUT }?.let { runCatching { Instant.parse(it.time) }.getOrNull() }
            val human = events.filter { it.actorKind == ActorKind.HUMAN.name.lowercase() }

            return TraceMetrics(
                schemaVersion = SCHEMA_VERSION,
                events = events.size,
                claims = claims.size,
                anchoredClaims = anchored,
                provenanceCoverage = share(anchored),
                closedClaims = closedClaims,
                evidenceClosure = share(closedClaims),
                timeToResultMs = if (start != null && result != null) result.toEpochMilli() - start.toEpochMilli() else null,
                humanActions = human.size,
                humanActionTypes = human.groupingBy { it.type }.eachCount().toSortedMap(),
            )
        }

        /** A claim is closed when it has evidence and every piece of it is closed. */
        private fun closedClaim(claim: Event, seen: Set<Long>, closed: (String, Set<Long>) -> Boolean): Boolean {
            val evidence = claim.evidence.orEmpty()
            return evidence.isNotEmpty() && evidence.all { closed(it, seen) }
        }
    }
}
