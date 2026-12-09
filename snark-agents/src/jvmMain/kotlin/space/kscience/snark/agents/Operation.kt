package space.kscience.snark.agents

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.KSerializer
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.names.Name
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.pkg.renderOptions
import space.kscience.dataforge.misc.DfType
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage
import space.kscience.snark.check.CheckReportData
import java.nio.file.Path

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

    /** Name of the MCP tool of the operation; by default the identifier with `_` for `.`: `object_get`. */
    public val toolName: String get() = id.replace('.', '_')

    public val effect: Effect

    /** The right an actor needs to call the operation: `package.read`, `package.check`. */
    public val scope: String

    /** Serializers define the JSON form and the JSON schema of the input and the output. */
    public val inputSerializer: KSerializer<I>
    public val outputSerializer: KSerializer<O>

    public suspend fun invoke(context: OperationContext, input: I): O

    /**
     * Addresses of other package versions that a call read, written to its event as [Event.related]:
     * `version.compare` gives the old version. None by default.
     */
    public fun relatedAddresses(input: I, output: O): List<String> = emptyList()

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
public class OperationContext private constructor(
    public val pkg: ResearchPackage,
    public val profile: JournalProfile,
    public val actor: Actor,
    public val events: EventLog,
    private val cache: DocumentCache,
    /** Where a long operation reports how far it is; MCP sends it as progress notifications. */
    public val progress: ProgressReporter = ProgressReporter.NONE,
    /** Where `package.build` writes; `build/snark` of the package unless the caller (`snark build --out`) sets it. */
    public val buildDirectory: Path = pkg.root.resolve("build/snark"),
) {
    public constructor(pkg: ResearchPackage, profile: JournalProfile, actor: Actor, events: EventLog) :
            this(pkg, profile, actor, events, DocumentCache())

    /** The same package, profile, log and rendered document for another [actor]. */
    public fun withActor(actor: Actor): OperationContext =
        OperationContext(pkg, profile, actor, events, cache, progress, buildDirectory)

    /** The same context that reports progress to [progress]. */
    public fun withProgress(progress: ProgressReporter): OperationContext =
        OperationContext(pkg, profile, actor, events, cache, progress, buildDirectory)

    /** The same context that builds into [directory]. */
    public fun withBuildDirectory(directory: Path): OperationContext =
        OperationContext(pkg, profile, actor, events, cache, progress, directory)

    /**
     * Address of the package version or, with a [key], of its node:
     * `snark://<journal>/<package-id>@<versionHash>#<key>`.
     */
    public fun address(key: String? = null): String = objectAddress(profile, pkg, key)

    /**
     * The package rendered from its root with the profile. It is rendered once for this object: a package
     * version does not change. The [context] must have the plugins the package needs.
     */
    public suspend fun document(context: Context): ResolvedDocument = cache.mutex.withLock {
        cache.document ?: ExportPageContext(context, Name.EMPTY)
            .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(profile))
            .also { cache.document = it }
    }

    /** The report of the last `package.check` of this version in this session; null if none ran. */
    public val lastCheck: CheckReportData? get() = cache.lastCheck

    /** Keeps [report] as the [lastCheck]. */
    public fun recordCheck(report: CheckReportData) {
        cache.lastCheck = report
    }

    /** The package as a graph of nodes, see [ResearchObject]. */
    public suspend fun researchObject(context: Context): ResearchObject =
        ResearchObject.build(pkg, profile, document(context))
}

/**
 * Receives the progress of a long operation: [progress] grows with every step, [total] is known or `null`.
 */
public fun interface ProgressReporter {
    public suspend fun report(progress: Double, total: Double?, message: String?)

    public companion object {
        /** Progress that nobody watches. */
        public val NONE: ProgressReporter = ProgressReporter { _, _, _ -> }
    }
}

/** The rendered document of a package version, shared by the contexts of one session. */
private class DocumentCache {
    val mutex = Mutex()
    var document: ResolvedDocument? = null

    @Volatile
    var lastCheck: CheckReportData? = null
}
