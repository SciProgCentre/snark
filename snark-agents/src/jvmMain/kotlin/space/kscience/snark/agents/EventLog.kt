package space.kscience.snark.agents

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/**
 * One record of the event log: an operation that was called.
 *
 * @param seq number of the event in its log, from 1; assigned by the log
 * @param type kind of the event; an operation call is [TOOL_CALL]
 * @param time when the call started, ISO-8601 in UTC
 * @param actor identifier of the caller
 * @param actorKind `human`, `agent` or `service`
 * @param target address of the package version, with the version hash
 * @param operation identifier of the operation
 * @param arguments the input of the operation as JSON; null if it could not be read
 * @param resultHash `sha256:<hex>` of the output JSON; null if the call gave no output
 * @param durationMs duration of the call in milliseconds
 * @param outcome [OK], [DENIED] or [ERROR]
 * @param message why the call was denied or failed
 */
@Serializable
public data class Event(
    val seq: Long = 0,
    val type: String,
    val time: String,
    val actor: String,
    val actorKind: String,
    val target: String,
    val operation: String,
    val arguments: JsonElement? = null,
    val resultHash: String? = null,
    val durationMs: Long = 0,
    val outcome: String,
    val message: String? = null,
) {
    public companion object {
        public const val TOOL_CALL: String = "tool_call"
        public const val OK: String = "ok"
        public const val DENIED: String = "denied"
        public const val ERROR: String = "error"
    }
}

/**
 * An append-only log of events. Implementations are safe to call from several threads.
 */
public interface EventLog {
    /** Adds [event] to the log and returns it with its number in [Event.seq]. */
    public fun append(event: Event): Event
}

/** An event log kept in memory: for tests and for calls that need no trace. */
public class MemoryEventLog : EventLog {
    private val stored = mutableListOf<Event>()

    /** Events in the order they were added. */
    public val events: List<Event> get() = synchronized(stored) { stored.toList() }

    override fun append(event: Event): Event = synchronized(stored) {
        event.copy(seq = stored.size + 1L).also { stored += it }
    }
}
