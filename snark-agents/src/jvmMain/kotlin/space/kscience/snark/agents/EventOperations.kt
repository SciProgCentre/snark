package space.kscience.snark.agents

import kotlinx.serialization.Serializable
import space.kscience.dataforge.context.Context
import java.time.Instant

// LLM generated code: the operation event.append (R0-11 T8; owner decision 2026-11-17: effect PROPOSE, right
// package.read)

/**
 * An event an agent records about its own work.
 *
 * @param type `claim` or `output`
 * @param text the statement of a claim
 * @param anchors addresses of the nodes a claim is about, as `list_objects` gives them
 * @param evidence what supports a claim: node addresses or earlier events as `event:<seq>`
 * @param outputType the kind of an output: `review-report`, `diagnostics`, `summary`, `reviewer-suggestions`, `answer`
 * @param ref where an output is: an address, a path in `build/` or a URL
 */
@Serializable
public data class EventInput(
    val type: String,
    val text: String? = null,
    val anchors: List<String> = emptyList(),
    val evidence: List<String> = emptyList(),
    val outputType: String? = null,
    val ref: String? = null,
)

/** @param seq the number the event got in the log */
@Serializable
public data class EventAppended(val seq: Long)

/** An event that `event.append` does not accept; the message tells why. */
public class InvalidEventException(message: String) : IllegalArgumentException(message)

/**
 * The operation `event.append` (effect PROPOSE, right `package.read`): an agent adds a `claim` or an `output` to
 * the event log of its run. A claim must name existing nodes of the current package version and existing earlier
 * events; nothing in the package changes.
 *
 * @param context the context that renders the package, to know its nodes
 */
public fun eventOperations(context: Context): List<Operation<*, *>> = listOf(eventAppend(context))

private fun eventAppend(renderContext: Context) = object : Operation<EventInput, EventAppended> {
    override val id = "event.append"
    override val toolName = "event_append"
    override val title = "Record a claim of your work (a statement with the addresses of the nodes it is about and its " +
            "evidence) or an output (its type and where it is) in the event log of the package. Addresses must be " +
            "those of the current version, as list_objects gives them; earlier events are referred to as event:<seq>."
    override val effect = Effect.PROPOSE
    override val scope = "package.read"
    override val inputSerializer = EventInput.serializer()
    override val outputSerializer = EventAppended.serializer()

    override suspend fun invoke(context: OperationContext, input: EventInput): EventAppended {
        val event = when (input.type) {
            Event.CLAIM -> {
                // the nodes of the current version, and the package itself
                val addresses = context.researchObject(renderContext).nodes.map { it.address }.toSet() + context.address()
                val last = context.events.lastSeq
                fun known(reference: String): Boolean = if (reference.startsWith(Event.EVENT_REF)) {
                    reference.removePrefix(Event.EVENT_REF).toLongOrNull()?.let { it in 1..last } == true
                } else reference in addresses

                if (input.text.isNullOrBlank()) throw InvalidEventException("A claim needs its statement in `text`.")
                if (input.anchors.isEmpty()) throw InvalidEventException("A claim needs at least one node address in `anchors`.")
                input.anchors.filterNot { it in addresses }.takeIf { it.isNotEmpty() }?.let {
                    throw InvalidEventException("No node of the current version has the address ${it.joinToString()}; take addresses from list_objects.")
                }
                input.evidence.filterNot(::known).takeIf { it.isNotEmpty() }?.let {
                    throw InvalidEventException("Unknown evidence ${it.joinToString()}: use node addresses or event:<seq> of an earlier event.")
                }
                Event(type = Event.CLAIM, time = "", actor = "", actorKind = "", target = "", text = input.text,
                    anchors = input.anchors, evidence = input.evidence.ifEmpty { null })
            }

            Event.OUTPUT -> {
                if (input.outputType !in AgentManifest.OUTPUTS) {
                    throw InvalidEventException("`outputType` must be one of ${AgentManifest.OUTPUTS.joinToString()}.")
                }
                if (input.ref.isNullOrBlank()) throw InvalidEventException("An output needs `ref`: where the result is.")
                Event(type = Event.OUTPUT, time = "", actor = "", actorKind = "", target = "",
                    outputType = input.outputType, ref = input.ref)
            }

            else -> throw InvalidEventException("Only `claim` and `output` events can be appended, not '${input.type}'.")
        }
        val appended = context.events.append(
            event.copy(
                time = Instant.now().toString(), actor = context.actor.id,
                actorKind = context.actor.kind.name.lowercase(), target = context.address(),
            )
        )
        return EventAppended(appended.seq)
    }
}
