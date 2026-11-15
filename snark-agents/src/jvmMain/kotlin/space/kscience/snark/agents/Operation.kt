package space.kscience.snark.agents

import kotlinx.serialization.KSerializer
import space.kscience.dataforge.misc.DfType
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage

/**
 * What an operation does to the research object.
 *
 * [READ] reads it; [DERIVE] builds something from it without changing it (a check, a build); [PROPOSE] adds a
 * record to it without a new version; [DECIDE] changes the state of a process. Only [READ] and [DERIVE] are used
 * so far.
 */
public enum class Effect { READ, DERIVE, PROPOSE, DECIDE }

/**
 * An operation on a research object. CLI commands and MCP tools are derived from the operations of the catalog,
 * so a new capability is added as an operation.
 *
 * An operation is provided by a context plugin as content of type [DF_TYPE] and is called through
 * [OperationRunner], which checks the right and writes the event.
 */
@DfType(Operation.DF_TYPE)
public interface Operation<I, O> {
    /** Stable identifier: `object.get`, `package.check`. */
    public val id: String

    /** One line for a person or an agent that chooses an operation. */
    public val title: String

    public val effect: Effect

    /** The right an actor needs to call the operation: `package.read`, `package.check`. */
    public val scope: String

    /** Serializers define the JSON form and the JSON schema of the input and the output. */
    public val inputSerializer: KSerializer<I>
    public val outputSerializer: KSerializer<O>

    public suspend fun invoke(context: OperationContext, input: I): O

    public companion object {
        public const val DF_TYPE: String = "snark.operation"
    }
}

public enum class ActorKind { HUMAN, AGENT, SERVICE }

/**
 * Who calls an operation. A person and an agent are described in the same way.
 *
 * @param id identifier of the person, agent or service
 * @param owner the responsible person of an agent; null for a person
 * @param scopes rights granted for this run
 */
public class Actor(
    public val kind: ActorKind,
    public val id: String,
    public val owner: String? = null,
    public val scopes: Set<String> = emptySet(),
)

/**
 * Everything an operation works with. The journal profile is a parameter here: there is no current journal.
 *
 * @param events the log that [OperationRunner] writes to
 */
public class OperationContext(
    public val pkg: ResearchPackage,
    public val profile: JournalProfile,
    public val actor: Actor,
    public val events: EventLog,
) {
    /**
     * Address of the package version or, with a [key], of its node:
     * `snark://<journal>/<package-id>@<versionHash>#<key>`.
     */
    public fun address(key: String? = null): String =
        "snark://${profile.id}/${pkg.descriptor.id}@${pkg.versionHash}" + (key?.let { "#$it" } ?: "")
}
