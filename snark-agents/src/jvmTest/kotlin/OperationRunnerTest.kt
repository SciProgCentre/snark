package space.kscience.snark.agents

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.JsonPrimitive
import org.junit.jupiter.api.io.TempDir
import space.kscience.dataforge.context.AbstractPlugin
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.PluginFactory
import space.kscience.dataforge.context.PluginTag
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.asName
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import java.time.Instant
import kotlin.io.path.writeText
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OperationRunnerTest {

    /** Returns the package identifier followed by the input. */
    private object EchoOperation : Operation<String, String> {
        override val id = "test.echo"
        override val title = "Echo"
        override val effect = Effect.READ
        override val scope = "package.read"
        override val inputSerializer: KSerializer<String> = String.serializer()
        override val outputSerializer: KSerializer<String> = String.serializer()
        override suspend fun invoke(context: OperationContext, input: String) = "${context.pkg.descriptor.id}:$input"
    }

    /** Provides an operation through the context, as modules with operations do. */
    private class EchoPlugin : AbstractPlugin() {
        override val tag: PluginTag get() = Companion.tag

        override fun content(target: String): Map<Name, Any> = when (target) {
            Operation.DF_TYPE -> mapOf("echo".asName() to EchoOperation)
            else -> super.content(target)
        }

        companion object : PluginFactory<EchoPlugin> {
            override val tag: PluginTag = PluginTag("test.echo")
            override fun build(context: Context, meta: Meta): EchoPlugin = EchoPlugin()
        }
    }

    @Test
    fun callIsCheckedAgainstRightsAndLeavesAnEvent(@TempDir directory: Path) = runBlocking {
        directory.resolve("document.yaml").writeText("id: test-2026-0001\n")
        val context = Context {
            plugin(SnarkHtml)
            plugin(SnarkAgents)
            plugin(EchoPlugin)
        }
        val pkg = context.request(SnarkHtml).readPackage(directory)
        // the catalog is gathered from the plugins of the context
        val runner = context.request(SnarkAgents).runner { Instant.parse("2026-01-01T00:00:00Z") }
        assertContains(runner.operations.keys, "test.echo")

        val events = MemoryEventLog()
        fun actor(vararg scopes: String) = OperationContext(
            pkg, JournalProfile.DEFAULT, Actor(ActorKind.AGENT, "agent-1", "owner", scopes.toSet()), events
        )

        // without the right the operation is not run; the refusal is written to the log
        val denied = assertFailsWith<OperationDeniedException> {
            runner.run("test.echo", actor("package.check"), JsonPrimitive("a"))
        }
        assertContains(denied.message!!, "`package.read`")

        // with the right: the result, and an event with the actor, the address of the version and the result hash
        assertEquals(JsonPrimitive("test-2026-0001:a"), runner.run("test.echo", actor("package.read"), JsonPrimitive("a")))
        assertFailsWith<UnknownOperationException> { runner.run("test.missing", actor(), JsonPrimitive("a")) }

        val (refused, done) = events.events
        assertEquals(listOf(1L to Event.DENIED, 2L to Event.OK), events.events.map { it.seq to it.outcome })
        assertEquals(null, refused.resultHash)
        assertEquals(
            Event(
                seq = 2,
                type = Event.TOOL_CALL,
                time = "2026-01-01T00:00:00Z",
                actor = "agent-1",
                actorKind = "agent",
                target = "snark://snark-default/test-2026-0001@${pkg.versionHash}",
                operation = "test.echo",
                arguments = JsonPrimitive("a"),
                resultHash = done.resultHash,
                durationMs = 0,
                outcome = Event.OK,
            ),
            done
        )
        assertEquals(71, done.resultHash!!.length)
    }
}
