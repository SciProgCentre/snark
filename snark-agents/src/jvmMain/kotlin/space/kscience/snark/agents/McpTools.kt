package space.kscience.snark.agents

import io.modelcontextprotocol.kotlin.sdk.server.Server
import space.kscience.dataforge.context.Context
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ProgressNotification
import io.modelcontextprotocol.kotlin.sdk.types.ProgressNotificationParams
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PolymorphicKind
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

/**
 * JSON Schema of the values a serializer with this descriptor writes: objects with `properties` and `required`,
 * arrays, maps with string keys, enumerations and primitives. A nullable value also allows `null`.
 */
@OptIn(ExperimentalSerializationApi::class)
public fun SerialDescriptor.jsonSchema(): JsonObject {
    fun type(name: String): JsonElement = if (isNullable) {
        buildJsonArray { add(kotlinx.serialization.json.JsonPrimitive(name)); add(kotlinx.serialization.json.JsonPrimitive("null")) }
    } else {
        kotlinx.serialization.json.JsonPrimitive(name)
    }
    return buildJsonObject {
        when (kind) {
            StructureKind.CLASS, StructureKind.OBJECT -> {
                put("type", type("object"))
                put("properties", buildJsonObject {
                    (0 until elementsCount).forEach { put(getElementName(it), getElementDescriptor(it).jsonSchema()) }
                })
                put("required", buildJsonArray {
                    (0 until elementsCount).filterNot { isElementOptional(it) }
                        .forEach { add(kotlinx.serialization.json.JsonPrimitive(getElementName(it))) }
                })
            }

            StructureKind.LIST -> {
                put("type", type("array"))
                put("items", getElementDescriptor(0).jsonSchema())
            }

            StructureKind.MAP -> {
                put("type", type("object"))
                put("additionalProperties", getElementDescriptor(1).jsonSchema())
            }

            SerialKind.ENUM -> {
                put("type", type("string"))
                put("enum", buildJsonArray {
                    (0 until elementsCount).forEach { add(kotlinx.serialization.json.JsonPrimitive(getElementName(it))) }
                })
            }

            PrimitiveKind.STRING, PrimitiveKind.CHAR -> put("type", type("string"))
            PrimitiveKind.BOOLEAN -> put("type", type("boolean"))
            PrimitiveKind.FLOAT, PrimitiveKind.DOUBLE -> put("type", type("number"))
            is PrimitiveKind -> put("type", type("integer"))
            // any JSON value: JsonElement and polymorphic values
            is PolymorphicKind, SerialKind.CONTEXTUAL -> Unit
        }
    }
}

private fun SerialDescriptor.toolSchema(operation: String): ToolSchema {
    val schema = jsonSchema()
    require(schema["properties"] is JsonObject) {
        "Operation `$operation` can't be an MCP tool: its input and output must be objects, not ${serialName}."
    }
    return ToolSchema(
        properties = schema["properties"] as JsonObject,
        required = (schema["required"] as? kotlinx.serialization.json.JsonArray)
            ?.map { (it as kotlinx.serialization.json.JsonPrimitive).content },
    )
}

/**
 * An MCP server whose tools are the operations of this runner: one tool per operation, named
 * [Operation.toolName], with the input and output schemas of the serializers. The server has no list of tools of
 * its own, so a new operation of the catalog becomes a tool without a change here.
 *
 * A tool call goes through [OperationRunner.run]: the right is checked and the event is written. The result is
 * the output as structured JSON and as text; a failure is returned as an error result with the message.
 *
 * With a [renderContext], the server also has the resources of the package (manifest, fragments, labels, the last
 * check report) and the prompts `prepare-for-submission` and `fix-diagnostic`.
 *
 * @param renderContext the context that renders the package, for the resources
 * @param call gives the context of a call: the package, the profile, the actor and the event log
 */
public fun OperationRunner.mcpServer(
    info: Implementation = Implementation(name = "snark-package", version = "0"),
    renderContext: Context? = null,
    call: () -> OperationContext,
): Server = Server(
    serverInfo = info,
    options = ServerOptions(
        capabilities = ServerCapabilities(
            tools = ServerCapabilities.Tools(),
            resources = renderContext?.let { ServerCapabilities.Resources() },
            prompts = renderContext?.let { ServerCapabilities.Prompts() },
        )
    ),
).apply {
    renderContext?.let {
        addPackageResources(it, call)
        addPackagePrompts()
    }
    operations.values.forEach { operation ->
        addTool(
            name = operation.toolName,
            description = operation.title,
            inputSchema = operation.inputSerializer.descriptor.toolSchema(operation.id),
            outputSchema = operation.outputSerializer.descriptor.toolSchema(operation.id),
        ) { request ->
            try {
                // a client that sends a progress token gets the progress of long operations as notifications
                val token = request.meta?.progressToken
                val context = if (token == null) call() else call().withProgress { progress, total, message ->
                    notification(ProgressNotification(ProgressNotificationParams(token, progress, total, message)))
                }
                val output = run(operation.id, context, request.arguments ?: JsonObject(emptyMap()))
                CallToolResult(
                    content = listOf(TextContent(text = OperationRunner.json.encodeToString(JsonElement.serializer(), output))),
                    structuredContent = output as JsonObject,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                CallToolResult(content = listOf(TextContent(text = e.message ?: e.toString())), isError = true)
            }
        }
    }
}
