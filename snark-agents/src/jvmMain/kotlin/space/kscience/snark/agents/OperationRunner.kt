package space.kscience.snark.agents

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.JsonElement
import space.kscience.dataforge.context.AbstractPlugin
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.PluginFactory
import space.kscience.dataforge.context.PluginTag
import space.kscience.dataforge.context.gather
import space.kscience.dataforge.meta.Meta
import space.kscience.snark.check.PackageCheck
import space.kscience.snark.check.SnarkCheck
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.NameToken
import space.kscience.dataforge.names.asName
import java.security.MessageDigest
import java.time.Instant

/** The actor has no right to call the operation. The call is written to the event log as denied. */
public class OperationDeniedException(public val operation: String, public val scope: String, actor: String) :
    RuntimeException("Actor '$actor' has no right `$scope` required by the operation `$operation`.")

/** The catalog has no operation with this identifier. */
public class UnknownOperationException(public val operation: String) :
    RuntimeException("No operation `$operation` in the catalog.")

/**
 * Calls operations of a catalog. Every call goes the same way, whoever makes it (CLI, MCP server, test): the
 * right of the actor is checked, the operation is run, and one event is written to the log of the context.
 *
 * @param operations the catalog; an identifier must be unique
 * @param clock time source of the events
 */
public class OperationRunner(
    operations: Collection<Operation<*, *>>,
    private val clock: () -> Instant = Instant::now,
) {
    /** Operations by identifier, sorted by it. */
    public val operations: Map<String, Operation<*, *>> = operations.sortedBy { it.id }.associateBy { it.id }.also {
        require(it.size == operations.size) {
            "Operation identifiers are not unique: " +
                    operations.groupBy { o -> o.id }.filterValues { o -> o.size > 1 }.keys.sorted()
        }
    }

    /**
     * Runs [operation] with [input].
     *
     * @throws OperationDeniedException if the actor of the [context] lacks [Operation.scope]
     */
    public suspend fun <I, O> run(operation: Operation<I, O>, context: OperationContext, input: I): O {
        val started = clock()
        fun record(outcome: String, output: JsonElement? = null, message: String? = null, related: List<String> = emptyList()) = context.events.append(
            Event(
                type = Event.TOOL_CALL,
                time = started.toString(),
                actor = context.actor.id,
                actorKind = context.actor.kind.name.lowercase(),
                target = context.address(),
                operation = operation.id,
                arguments = runCatching { json.encodeToJsonElement(operation.inputSerializer, input) }.getOrNull(),
                resultHash = output?.let { sha256(json.encodeToString(JsonElement.serializer(), it)) },
                durationMs = clock().toEpochMilli() - started.toEpochMilli(),
                outcome = outcome,
                message = message,
                related = related.ifEmpty { null },
            )
        )

        if (operation.scope !in context.actor.scopes) {
            val denied = OperationDeniedException(operation.id, operation.scope, context.actor.id)
            record(Event.DENIED, message = denied.message)
            throw denied
        }
        val output = try {
            operation.invoke(context, input)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            record(Event.ERROR, message = e.message ?: e.toString())
            throw e
        }
        record(Event.OK, json.encodeToJsonElement(operation.outputSerializer, output), related = operation.relatedAddresses(input, output))
        return output
    }

    /**
     * Runs the operation [id] with the input and the output as JSON: the form used by CLI and MCP.
     *
     * @throws UnknownOperationException if the catalog has no such operation
     */
    public suspend fun run(id: String, context: OperationContext, input: JsonElement): JsonElement =
        runJson(operations[id] ?: throw UnknownOperationException(id), context, input)

    /**
     * Runs the operation [id] with a typed [input] and output, through the JSON form as a CLI command or an MCP
     * tool does, so every caller goes the same way.
     */
    public suspend fun <I, O> call(
        id: String,
        context: OperationContext,
        input: I,
        inputSerializer: KSerializer<I>,
        outputSerializer: KSerializer<O>,
    ): O = json.decodeFromJsonElement(outputSerializer, run(id, context, json.encodeToJsonElement(inputSerializer, input)))

    private suspend fun <I, O> runJson(operation: Operation<I, O>, context: OperationContext, input: JsonElement) =
        json.encodeToJsonElement(
            operation.outputSerializer,
            run(operation, context, json.decodeFromJsonElement(operation.inputSerializer, input))
        )

    public companion object {
        /** JSON form of inputs, outputs and events. */
        public val json: Json = Json { encodeDefaults = true }

        private fun sha256(text: String): String = "sha256:" +
                MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

/**
 * The operation catalog of a context: operations provided by its plugins as content of type [Operation.DF_TYPE].
 */
public class SnarkAgents : AbstractPlugin() {
    override val tag: PluginTag get() = Companion.tag

    // package.check needs the check catalog
    override fun dependsOn(): Map<PluginFactory<*>, Meta> = mapOf(SnarkCheck to Meta.EMPTY)

    // the operations of this module, and its checks for the check catalog; other plugins add theirs in the same way
    override fun content(target: String): Map<Name, Any> = when (target) {
        Operation.DF_TYPE -> (readOperations(context) + graphOperations(context) + checkOperations(context) + buildOperation(context) + compareOperation(context) + eventOperations(context)).associateBy { NameToken(it.id).asName() }
        PackageCheck.DF_TYPE -> graphChecks.associateBy { NameToken(it.id).asName() }
        else -> super.content(target)
    }

    /** Operations of the context and its parents, sorted by identifier. */
    public val operations: List<Operation<*, *>>
        get() = context.gather<Operation<*, *>>(Operation.DF_TYPE, inherit = true).values.sortedBy { it.id }

    /** A runner over [operations]. */
    public fun runner(clock: () -> Instant = Instant::now): OperationRunner = OperationRunner(operations, clock)

    public companion object : PluginFactory<SnarkAgents> {
        override val tag: PluginTag = PluginTag("snark.agents")
        override fun build(context: Context, meta: Meta): SnarkAgents = SnarkAgents()
    }
}
