package space.kscience.snark.agents

import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.names.Name
import space.kscience.snark.check.CachedCheckHttp
import space.kscience.snark.check.CheckContext
import space.kscience.snark.check.CheckHttp
import space.kscience.snark.check.CheckReport
import space.kscience.snark.check.KtorCheckHttp
import space.kscience.snark.check.packageChecks
import space.kscience.snark.check.runChecks
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.ExportPageContext
import space.kscience.snark.html.document.renderDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import space.kscience.snark.pkg.renderOptions
import java.nio.file.Path

// LLM generated code: the command logic behind CLI commands and operations (R0-11 T3; owner decision 2026-11-16:
// it lives in snark-agents, so that snark-cli is only argument parsing over OperationRunner)

/**
 * @param offline network checks are not run; offline is the default, as in `snark check --offline`
 * @param groups check groups to run (`manifest`, `structure`, `references`, `artifacts`, `declarations`); all if null
 * @param tool the version written into the report
 */
public data class CheckOptions(
    val offline: Boolean = true,
    val groups: Set<String>? = null,
    val tool: String = CheckReport.TOOL,
)

/**
 * The logic of package commands. A function returns a structured result and prints nothing: the CLI and the MCP
 * server call it through the operations of the catalog.
 */
public object SnarkCommands {

    /**
     * The operation context of a person who runs a command on the package in [root] (`snark check`, the Gradle task
     * `snarkCheck`): the journal profile is [profile] or the one the manifest names (a lookup warning goes to
     * [warn]), the actor has the rights [scopes], and the events go to [events], by default `.snark/events.jsonl` of
     * the package.
     *
     * @throws space.kscience.snark.pkg.PackageReadException if [root] is not a readable package
     */
    public fun open(
        context: Context,
        root: Path,
        profile: Path?,
        scopes: Set<String>,
        events: Path? = null,
        actor: String = System.getProperty("user.name") ?: "user",
        warn: (String) -> Unit = {},
    ): OperationContext {
        val pkg = context.request(SnarkHtml).readPackage(root.toAbsolutePath().normalize())
        val lookup = pkg.findProfile(explicit = profile)
        lookup.warning?.let { warn("warning ${it.code}: ${it.message}") }
        val log = FileEventLog(events?.toAbsolutePath() ?: pkg.root.resolve(FileEventLog.DEFAULT_PATH))
        return OperationContext(pkg, lookup.profile, Actor(ActorKind.HUMAN, actor, scopes = scopes), log)
    }

    /** Check groups of the R0 catalog. */
    public val CHECK_GROUPS: Set<String> = setOf("manifest", "structure", "references", "artifacts", "declarations")

    /**
     * Checks the package [pkg] for the journal of [profile]. The package is rendered for export in strict mode with
     * the plugins of [context] (citations, math), then the checks of the context run. With the network, responses
     * are cached in `.snark/cache/http` of the package.
     *
     * @param progress gets one step for the rendering and one for each check
     */
    public suspend fun check(
        context: Context,
        pkg: ResearchPackage,
        profile: JournalProfile,
        options: CheckOptions = CheckOptions(),
        progress: ProgressReporter = ProgressReporter.NONE,
    ): CheckReport {
        options.groups?.let { groups ->
            val unknown = groups - CHECK_GROUPS
            require(unknown.isEmpty()) { "Unknown check groups $unknown; the groups are ${CHECK_GROUPS.sorted()}." }
        }
        val checks = context.packageChecks().filter { options.groups == null || it.group in options.groups }
        val total = (checks.size + 1).toDouble()

        progress.report(0.0, total, "Rendering the package")
        val document = ExportPageContext(context, Name.EMPTY)
            .renderDocument(pkg.content, Name.EMPTY, pkg.document, pkg.renderOptions(profile, strict = true))

        suspend fun run(http: CheckHttp) = runChecks(
            CheckContext(pkg, profile, document, options.offline, http), checks, options.tool,
        ) { done, _, check -> progress.report(done + 1.0, total, "Check ${check.id}") }

        val report = if (options.offline) run(CheckHttp.NONE) else KtorCheckHttp().use { network ->
            run(CachedCheckHttp(network, pkg.root.resolve(CachedCheckHttp.DEFAULT_PATH)))
        }
        progress.report(total, total, "Done")
        return report
    }

    /**
     * Creates a package in [target] from the template of the journal [profile] (`template/` of the profile
     * directory): copies its files, sets `id`, `profile` and `language` in `document.yaml` and adds `.gitignore`,
     * `.gitattributes` and `.snarkignore`. Returns the package directory. It is not an operation of the catalog: it
     * creates a package rather than working on one.
     *
     * @throws InitException if the package can't be created; the message tells why
     */
    public fun init(target: Path, profile: JournalProfile, options: InitOptions = InitOptions()): Path =
        initPackage(target, profile, options)

    /**
     * Builds the package [pkg] for the journal of [profile] into `build/snark/` of the package or
     * [BuildOptions.out]: the formats of [options] and the manifests `MANIFEST.sha256` and `build-manifest.json`.
     *
     * ```text
     * build/snark/
     *   html/index.html, figures/…   # the static article
     *   MANIFEST.sha256              # canonical file list of the package version
     *   build-manifest.json
     * ```
     *
     * The package is rendered for export, in strict mode by default, with the plugins of [context]. Errors of the
     * document do not stop the build: they are in the result. The same package with the same tools gives the same
     * files.
     *
     * @param progress gets one step for the rendering, one for each format and one for the manifests
     */
    public suspend fun build(
        context: Context,
        pkg: ResearchPackage,
        profile: JournalProfile,
        options: BuildOptions = BuildOptions(),
        progress: ProgressReporter = ProgressReporter.NONE,
    ): BuildResult = buildPackage(context, pkg, profile, options, progress)

    /** Reads the package in [root], finds its journal profile as `snark` does, and builds it, see [build]. */
    public suspend fun build(root: Path, context: Context, options: BuildOptions = BuildOptions()): BuildResult {
        val pkg = context.request(SnarkHtml).readPackage(root)
        return build(context, pkg, pkg.findProfile().profile, options)
    }

    /** Reads the package in [root], finds its journal profile as `snark` does, and checks it, see [check]. */
    public suspend fun check(root: Path, context: Context, options: CheckOptions = CheckOptions()): CheckReport {
        val pkg = context.request(SnarkHtml).readPackage(root)
        return check(context, pkg, pkg.findProfile().profile, options)
    }
}
