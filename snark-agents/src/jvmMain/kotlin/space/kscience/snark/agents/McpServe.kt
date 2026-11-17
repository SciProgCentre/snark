package space.kscience.snark.agents

import io.ktor.server.application.Application
import io.modelcontextprotocol.kotlin.sdk.server.StdioServerTransport
import io.modelcontextprotocol.kotlin.sdk.server.mcpStreamableHttp
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.io.Sink
import kotlinx.io.Source
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.listPackageFiles
import space.kscience.snark.pkg.readPackage
import space.kscience.snark.pkg.versionHash
import java.nio.file.Path

// LLM generated code: serving the package server over stdio and streamable HTTP (R0-11 T5)

/** The rights of an MCP client of the package server: it reads, checks and builds the package. */
public val MCP_SCOPES: Set<String> = setOf("package.read", CHECK_SCOPE, BUILD_SCOPE)

/** The name and version the package server gives to its clients. */
public val PACKAGE_SERVER_INFO: Implementation get() = Implementation(name = "snark-package", version = snarkVersion)

/**
 * The package in [root] as a server sees it while the author keeps editing it: [context] gives the operation
 * context of the current version. The package is read again only when its files change (the version hash is
 * computed on every call), so one version is rendered once, and a call never sees an old version.
 *
 * @param profile the journal profile of a package version
 */
public class LivePackage(
    private val renderContext: Context,
    private val root: Path,
    private val actor: Actor,
    private val events: EventLog,
    private val profile: (ResearchPackage) -> JournalProfile,
) {
    private var current: OperationContext? = null

    /** The operation context of the current version of the package. */
    @Synchronized
    public fun context(): OperationContext {
        val hash = versionHash(listPackageFiles(root))
        current?.takeIf { it.pkg.versionHash == hash }?.let { return it }
        val pkg = renderContext.request(SnarkHtml).readPackage(root)
        return OperationContext(pkg, profile(pkg), actor, events).also { current = it }
    }
}

/**
 * The package in [root] as the package server serves it: the client is an agent with [MCP_SCOPES] whose owner is
 * the user who started the server, and the profile is [profile] or the one the manifest names (a lookup warning is
 * given to [warn] once). Calls are written to [events], by default `.snark/events.jsonl` of the package. The
 * package is read at once, so a directory that is not a package fails here.
 *
 * @throws space.kscience.snark.pkg.PackageReadException if [root] is not a readable package
 */
public fun packageServer(
    context: Context,
    root: Path,
    profile: Path?,
    events: EventLog = FileEventLog(root.resolve(FileEventLog.DEFAULT_PATH)),
    warn: (String) -> Unit = {},
): LivePackage {
    val explicit = profile?.let(JournalProfile::read)
    val actor = Actor(ActorKind.AGENT, "mcp-client", owner = System.getProperty("user.name"), scopes = MCP_SCOPES)
    var warned = false
    return LivePackage(context, root, actor, events) { pkg ->
        explicit ?: pkg.findProfile().let { lookup ->
            lookup.warning?.takeIf { !warned }?.let { warned = true; warn("warning ${it.code}: ${it.message}") }
            lookup.profile
        }
    }.also { it.context() }
}

/**
 * Serves the tools of this catalog to one client over stdio ([input] and [output], the standard streams of
 * `snark mcp`) until the client closes the session. With a [renderContext] the server has the resources and prompts
 * of the package as well.
 */
public suspend fun OperationRunner.serveStdio(
    input: Source,
    output: Sink,
    info: Implementation = PACKAGE_SERVER_INFO,
    renderContext: Context? = null,
    call: () -> OperationContext,
) {
    val session = mcpServer(info, renderContext, call).createSession(StdioServerTransport(input, output))
    val closed = CompletableDeferred<Unit>()
    session.onClose { closed.complete(Unit) }
    closed.await()
}

/**
 * Serves the tools of [runner] over streamable HTTP at `/mcp` of this application. Requests whose `Host` is not
 * the local host are refused (DNS rebinding protection of the SDK), so the server is for local clients. With a
 * [renderContext] the server has the resources and prompts of the package as well.
 */
public fun Application.packageMcp(
    runner: OperationRunner,
    info: Implementation = PACKAGE_SERVER_INFO,
    renderContext: Context? = null,
    call: () -> OperationContext,
) {
    mcpStreamableHttp { runner.mcpServer(info, renderContext, call) }
}
