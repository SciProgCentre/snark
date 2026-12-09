package space.kscience.snark.agents

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer
import org.jsoup.nodes.Element
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.context.request
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.get
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.html.document.ResolvedDocument
import space.kscience.snark.pkg.JournalProfile
import space.kscience.snark.pkg.ResearchPackage
import space.kscience.snark.pkg.findProfile
import space.kscience.snark.pkg.readPackage
import java.nio.file.Path
import java.security.MessageDigest
import kotlin.io.path.Path

// LLM generated code: the comparison of two versions of a package and the class of the edit (R1-13 T3)

/**
 * The hashes of a node in one version of a package.
 *
 * @param source what the author wrote: the file of a fragment, a figure or an artifact, the metadata of a layer or a
 * declaration; a node without a source of its own (a section, a statement, an equation) has its rendered HTML with
 * the numbers of labels and references removed
 * @param rendered what the reader sees: the HTML of the node in the rendered document, numbers included
 * @param renderedWithoutNumbers [rendered] with the numbers of labels and references removed
 */
public data class NodeHashes(val source: String, val rendered: String, val renderedWithoutNumbers: String)

/** @param change `changed`, `added` or `removed` */
@Serializable
public data class NodeChange(val key: String, val type: String, val kind: String? = null, val change: String)

/**
 * A node whose rendered HTML differs between the versions. [numbersOnly]: only numbers of labels and references
 * differ, the node moved in the order of its counter.
 */
@Serializable
public data class RenderedChange(val key: String, val type: String, val kind: String? = null, val numbersOnly: Boolean)

/**
 * The result of `version.compare` (`snark compare`, MCP `compare_versions`), `docs/schemas/version-compare.schema.json`.
 *
 * @param old address of the old version
 * @param new address of the new version
 * @param delta Δ: nodes whose source changed, was added or removed, in the order of the new version, then removed ones
 * @param revisionClass the highest kind in [delta] by rank; null if Δ is empty or the edit brings a new
 * [newViolations] entry, which stands for the class
 * @param impact ↑Δ in the new version, with paths
 * @param violationsBefore `kind.against-evidence` problems of the old version
 * @param violationsAfter the same of the new version
 * @param newViolations problems of [violationsAfter] that the old version does not have
 * @param rendered nodes present in both versions whose rendered HTML differs
 */
@Serializable
public data class VersionComparison(
    val schemaVersion: Int = VERSION_COMPARE_SCHEMA_VERSION,
    val old: String,
    val new: String,
    val delta: List<NodeChange>,
    val revisionClass: String? = null,
    val impact: List<ClosureNode>,
    val violationsBefore: List<BuildDiagnostic>,
    val violationsAfter: List<BuildDiagnostic>,
    val newViolations: List<BuildDiagnostic>,
    val rendered: List<RenderedChange>,
)

/** The version of [VersionComparison]. */
public const val VERSION_COMPARE_SCHEMA_VERSION: Int = 1

/**
 * @param old directory of the old version of the package, absolute or relative to the package directory
 * @param oldProfile directory of the journal profile of the old version; by default the profile its manifest names,
 * or, if that is not found, the profile of the new version
 */
@Serializable
public data class CompareInput(val old: String, val oldProfile: String? = null)

private fun sha256(bytes: ByteArray): String =
    "sha256:" + MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

private fun sha256(text: String): String = sha256(text.toByteArray(Charsets.UTF_8))

/** [element] with the numbers of labels, references and citations removed, as HTML. */
private fun withoutNumbers(element: Element): String {
    val copy = element.clone()
    copy.select("[data-snark-number]").forEach { it.removeAttr("data-snark-number") }
    copy.select("a.snark-label, a.snark-ref, a.snark-cite-ref, .snark-backrefs").forEach { it.empty() }
    return copy.outerHtml()
}

/** HTML of the nodes of a fragment with the numbers removed: the same as [withoutNumbers] on a wrapper. */
private fun withoutNumbers(html: String): String =
    withoutNumbers(org.jsoup.Jsoup.parseBodyFragment(html).body())

/** The hashes of every node of [graph], the research object of [pkg] rendered as [document]. */
public fun nodeHashes(pkg: ResearchPackage, graph: ResearchObject, document: ResolvedDocument): Map<String, NodeHashes> {
    val files = pkg.files.associate { it.path to "sha256:" + it.sha256 }
    fun fileOfData(name: String) = pkg.files.firstOrNull { it.path.substringBeforeLast(".").replace("/", ".") == name }
    fun same(hash: String) = NodeHashes(hash, hash, hash)
    fun html(html: String, source: String? = null): NodeHashes {
        val free = sha256(withoutNumbers(html))
        return NodeHashes(source ?: free, sha256(html), free)
    }
    fun element(element: Element?, source: String? = null): NodeHashes? = element?.let {
        val free = sha256(withoutNumbers(it))
        NodeHashes(source ?: free, sha256(it.outerHtml()), free)
    }

    return graph.nodes.associate { node ->
        val name = node.key.substringAfter('/')
        node.key to when (node.type) {
            ResearchObject.DOCUMENT -> html(document.body.html(), sha256(node.links.joinToString("\n") { "${it.type} ${it.target}" }))
            ResearchObject.FRAGMENT -> html(document.fragmentHtml(name) ?: "", fileOfData(name)?.let { files[it.path] })
            ResearchObject.LAYER -> same(node.hash ?: "")
            ResearchObject.ARTIFACT -> {
                val artifact = pkg.descriptor.artifacts.getOrNull((name.toIntOrNull() ?: 0) - 1)
                // an artifact in the package is its file; another one is its record in the manifest
                same(artifact?.ref?.removePrefix("./")?.let { files[it] } ?: ResearchObject.metaHash(artifact?.meta ?: Meta.EMPTY))
            }
            ResearchObject.DECLARATION -> same(ResearchObject.metaHash(pkg.descriptor.declarations?.get(name) ?: Meta.EMPTY))
            ResearchObject.DIAGRAM -> {
                val figure = document.body.select("figure").firstOrNull { it.selectFirst("> img")?.attr("src")?.endsWith("$name.svg") == true }
                // the file name of a diagram is the hash of its source
                element(figure, sha256(name)) ?: same(sha256(name))
            }
            else -> {
                val owner = document.labels[node.key]?.let(document::ownerOf)
                // a figure of an image is its file
                val image = owner?.takeIf { node.type == "figure" }?.selectFirst("img[src]")?.attr("src")
                    ?.removePrefix("/")?.let { files[it] }
                element(owner, image) ?: same(sha256(""))
            }
        }
    }
}

/** One version of a package as compared: its address, graph, hashes and `kind.against-evidence` problems. */
private class Version(val address: String, val graph: ResearchObject, val hashes: Map<String, NodeHashes>, val violations: List<BuildDiagnostic>)

private suspend fun OperationContext.version(context: Context): Version {
    val graph = researchObject(context)
    return Version(address(), graph, nodeHashes(pkg, graph, document(context)), graph.evidenceViolations().map { it.toData() })
}

/** Compares the [old] version with the [new] one. */
private fun compare(old: Version, new: Version): VersionComparison {
    val changed = new.graph.nodes.mapNotNull { node ->
        val before = old.hashes[node.key]
        when {
            before == null -> NodeChange(node.key, node.type, node.kind, "added")
            before.source != new.hashes.getValue(node.key).source -> NodeChange(node.key, node.type, node.kind, "changed")
            else -> null
        }
    }
    val removed = old.graph.nodes.filter { new.graph[it.key] == null }.map { NodeChange(it.key, it.type, it.kind, "removed") }
    val delta = changed + removed

    // the impact of a removed node is taken in the old version, as far as its nodes are in the new one
    val impact = new.graph.impact(changed.map { it.key }).nodes.takeIf { changed.isNotEmpty() }.orEmpty()
    val removedImpact = if (removed.isEmpty()) emptyList() else
        old.graph.impact(removed.map { it.key }).nodes.filter { new.graph[it.node.key] != null && impact.none { i -> i.node.key == it.node.key } }

    val newViolations = new.violations.filter { after -> old.violations.none { it.code == after.code && it.message == after.message } }
    val revisionClass = delta.mapNotNull { it.kind }.maxByOrNull { ResearchObject.KIND_RANKS[it] ?: -1 }
        .takeIf { newViolations.isEmpty() }

    val rendered = new.graph.nodes.mapNotNull { node ->
        val before = old.hashes[node.key] ?: return@mapNotNull null
        val after = new.hashes.getValue(node.key)
        if (before.rendered == after.rendered) null
        else RenderedChange(node.key, node.type, node.kind, numbersOnly = before.renderedWithoutNumbers == after.renderedWithoutNumbers)
    }
    return VersionComparison(
        old = old.address, new = new.address, delta = delta, revisionClass = revisionClass,
        impact = impact + removedImpact, violationsBefore = old.violations, violationsAfter = new.violations,
        newViolations = newViolations, rendered = rendered,
    )
}

/**
 * Opens the old version in [input] next to the package of [session]: the package read in the [renderContext], with
 * the profile of [CompareInput.oldProfile], the one its manifest names, or the profile of [session].
 */
public fun openOldVersion(renderContext: Context, session: OperationContext, input: CompareInput): OperationContext {
    fun resolve(path: String): Path = session.pkg.root.resolve(Path(path)).toAbsolutePath().normalize()
    val pkg = renderContext.request(SnarkHtml).readPackage(resolve(input.old))
    val profile = input.oldProfile?.let { JournalProfile.read(resolve(it)) }
        ?: pkg.findProfile().let { if (it.warning == null) it.profile else session.profile }
    return OperationContext(pkg, profile, session.actor, MemoryEventLog())
}

/** The operation `version.compare` (needs `package.read`). */
public fun compareOperation(renderContext: Context): Operation<CompareInput, VersionComparison> = object : Operation<CompareInput, VersionComparison> {
    override val id = "version.compare"
    override val toolName = "compare_versions"
    override val title = "Compare an old version of the package (a directory) with this one: the changed nodes Δ with " +
            "their kinds, the class of the edit, the impact ↑Δ, evidence problems before and after, and the nodes " +
            "whose rendered HTML changed."
    override val effect = Effect.DERIVE
    override val scope = "package.read"
    override val inputSerializer: KSerializer<CompareInput> = serializer()
    override val outputSerializer: KSerializer<VersionComparison> = serializer()

    override suspend fun invoke(context: OperationContext, input: CompareInput): VersionComparison =
        compare(openOldVersion(renderContext, context, input).version(renderContext), context.version(renderContext))

    override fun relatedAddresses(input: CompareInput, output: VersionComparison): List<String> = listOf(output.old)
}
