package space.kscience.snark.agents

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import kotlin.io.path.createDirectories

// LLM generated code: the event log v0 (R0-11 T1, file log and event types of T8)

/**
 * One record of the event log v0 (`docs/schemas/event.schema.json`), one JSON line in a file. The log is only
 * appended to; a trace of an agent run is a slice of it.
 *
 * Every event has [eventVersion], [seq], [type], [time], the actor and the [target]. The other fields depend on
 * the type: an operation call ([TOOL_CALL]) has [operation], [arguments], [resultHash], [durationMs], [outcome]
 * and [message]; a [CLAIM] has [text], [anchors] and [evidence]; an [OUTPUT] has [outputType] and [ref].
 *
 * @param seq number of the event in its log, from 1; assigned by the log
 * @param time when the event happened (for a call, when it started), ISO-8601 in UTC
 * @param actor identifier of the person, agent or service
 * @param actorKind `human`, `agent` or `service`
 * @param target address of the package version, with the version hash
 * @param anchors addresses of the nodes of the package a claim is about
 * @param related for a tool call, addresses of other package versions the operation read: the old version for
 * `version.compare`
 * @param evidence what supports a claim: addresses of nodes, or earlier events as `event:<seq>`
 * @param ref where an output is: an address, a path in `build/` or a URL
 */
@Serializable
public data class Event(
    val eventVersion: Int = VERSION,
    val seq: Long = 0,
    val type: String,
    val time: String,
    val actor: String,
    val actorKind: String,
    val target: String,
    val operation: String? = null,
    val arguments: JsonElement? = null,
    val resultHash: String? = null,
    val durationMs: Long? = null,
    val outcome: String? = null,
    val message: String? = null,
    val text: String? = null,
    val anchors: List<String>? = null,
    val evidence: List<String>? = null,
    val outputType: String? = null,
    val ref: String? = null,
    val related: List<String>? = null,
) {
    public companion object {
        /** The version of the event format. */
        public const val VERSION: Int = 0

        public const val RUN: String = "run"
        public const val MODEL_CALL: String = "model_call"
        public const val TOOL_CALL: String = "tool_call"
        public const val CLAIM: String = "claim"
        public const val HUMAN_ACTION: String = "human_action"
        public const val OUTPUT: String = "output"
        public const val ERROR_EVENT: String = "error"

        /** The types of v0. */
        public val TYPES: List<String> = listOf(RUN, MODEL_CALL, TOOL_CALL, CLAIM, HUMAN_ACTION, OUTPUT, ERROR_EVENT)

        public const val OK: String = "ok"
        public const val DENIED: String = "denied"
        public const val ERROR: String = "error"

        /** The prefix of a reference to an event of the same log: `event:12`. */
        public const val EVENT_REF: String = "event:"
    }
}

/**
 * An append-only log of events. Implementations are safe to call from several threads.
 */
public interface EventLog {
    /** Adds [event] to the log and returns it with its number in [Event.seq]. */
    public fun append(event: Event): Event

    /** The number of the last event, 0 for an empty log. */
    public val lastSeq: Long
}

/** An event log kept in memory: for tests and for calls that need no trace. */
public class MemoryEventLog : EventLog {
    private val stored = mutableListOf<Event>()

    /** Events in the order they were added. */
    public val events: List<Event> get() = synchronized(stored) { stored.toList() }

    override val lastSeq: Long get() = synchronized(stored) { stored.size.toLong() }

    override fun append(event: Event): Event = synchronized(stored) {
        event.copy(seq = stored.size + 1L).also { stored += it }
    }
}

/**
 * An event log in a JSON Lines file, one event per line. Appends are serialized by a lock on the file, so the
 * commands and the package server of one package write one log with continuous numbers.
 */
public class FileEventLog(public val file: Path) : EventLog {

    // a file lock serializes processes; threads of one process, which can't hold two locks of one file, share a monitor
    private val monitor: Any = monitors.computeIfAbsent(file.toAbsolutePath().normalize().toString()) { Any() }

    private fun <T> locked(block: (FileChannel) -> T): T = synchronized(monitor) {
        file.toAbsolutePath().parent?.createDirectories()
        FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE).use { channel ->
            channel.lock().use { block(channel) }
        }
    }

    /**
     * The number of the last line of the file, read from its end through the locked [channel]: on Windows a locked
     * file can't be read by another handle.
     */
    private fun lastSeqOf(channel: FileChannel): Long {
        val one = ByteBuffer.allocate(1)
        fun byteAt(position: Long): Int {
            one.clear()
            channel.read(one, position)
            return one.get(0).toInt()
        }
        var position = channel.size() - 1
        // skip the line end of the last line, then find the start of that line
        while (position >= 0 && byteAt(position).let { it == '\n'.code || it == '\r'.code }) position--
        val end = position
        while (position >= 0 && byteAt(position) != '\n'.code) position--
        if (end < 0) return 0
        val line = ByteBuffer.allocate((end - position).toInt())
        channel.read(line, position + 1)
        return json.parseToJsonElement(line.array().decodeToString()).jsonObject["seq"]!!.jsonPrimitive.long
    }

    override val lastSeq: Long get() = locked { lastSeqOf(it) }

    override fun append(event: Event): Event = locked { channel ->
        val numbered = event.copy(seq = lastSeqOf(channel) + 1)
        channel.position(channel.size())
        channel.write(ByteBuffer.wrap((json.encodeToString(Event.serializer(), numbered) + "\n").toByteArray()))
        numbered
    }

    public companion object {
        /** The log of a package: `.snark/events.jsonl`, not a part of the package version. */
        public const val DEFAULT_PATH: String = ".snark/events.jsonl"

        private val monitors = java.util.concurrent.ConcurrentHashMap<String, Any>()

        // absent values are left out, so each line has the fields of its type
        private val json = Json { explicitNulls = false; encodeDefaults = true }

        /** Reads the events of [file]. */
        public fun read(file: Path): List<Event> = file.toFile().readLines().filter { it.isNotBlank() }
            .map { json.decodeFromString(Event.serializer(), it) }
    }
}
