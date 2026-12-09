package space.kscience.snark.agents

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.serializer
import space.kscience.dataforge.context.Context
import space.kscience.dataforge.data.asSequence
import space.kscience.dataforge.names.Name
import space.kscience.dataforge.names.NameToken
import space.kscience.snark.pkg.ResearchPackage

// LLM generated code: the derivation graph and its closures as operations of the catalog (R1-12 T5)

/**
 * The research object as a graph: `snark graph --json` and the operation `object.graph`.
 *
 * @param address the address of the package version, `snark://<journal>/<package-id>@<versionHash>`
 * @param nodes nodes with their links, in document order; a link is stored at the node that depends on its target
 * @param diagnostics problems found while the graph was built, such as `graph.target.unknown`
 */
@Serializable
public data class ObjectGraph(
    val address: String,
    val nodes: List<ObjectNode>,
    val diagnostics: List<BuildDiagnostic> = emptyList(),
    val stats: GraphStats? = null,
)

/**
 * The size of a package and its graph, with the names of the paper (section 7.1).
 *
 * @param nodes number of nodes by type, types sorted
 * @param links number of links by type, types sorted
 * @param N leaves of the data tree of the package: data items as read, without `.snark/`, `build/` and the files
 * that `.snarkignore` excludes
 * @param d depth of the tree of names: the most tokens in the name of a leaf
 * @param L the longest path over `derived-from` and `transcludes` links, in links; null if the graph has a cycle
 * @param cycles cycles over `derived-from`, `transcludes` and `layered-by` links, as `graph.cycle` reports them
 */
@Serializable
public data class GraphStats(
    val nodes: Map<String, Int>,
    val links: Map<String, Int>,
    val N: Int,
    val d: Int,
    val L: Int?,
    val cycles: Int,
)

/** The statistics of [graph], the research object of [pkg]. */
public fun graphStats(pkg: ResearchPackage, graph: ResearchObject): GraphStats {
    // a leaf counts if it is read from a file of the version: the data name of a file is its path without the extension
    // (a file such as `.gitignore` has no name without the extension and is not data)
    val fileNames = pkg.files.mapNotNull { file ->
        val segments = file.path.split("/")
        val last = segments.last().substringBeforeLast(".")
        if (last.isEmpty()) null else Name(segments.dropLast(1).map(::NameToken) + NameToken(last))
    }.toSet()
    val leaves = pkg.content.asSequence().map { it.name }.filter { it in fileNames }.toList()
    // the longest path over evidence links, by depth-first search with the length from each node remembered
    val cycles = graph.cycles()
    val longest = HashMap<String, Int>()
    fun length(key: String): Int = longest[key] ?: (graph[key]?.links.orEmpty()
        .filter { it.type in EVIDENCE_LINK_TYPES }.maxOfOrNull { 1 + length(it.target) } ?: 0).also { longest[key] = it }
    return GraphStats(
        nodes = graph.nodes.groupingBy { it.type }.eachCount().toSortedMap(),
        links = graph.nodes.flatMap { it.links }.groupingBy { it.type }.eachCount().toSortedMap(),
        N = leaves.size,
        d = leaves.maxOfOrNull { it.tokens.size } ?: 0,
        L = if (graph.cycles(EVIDENCE_LINK_TYPES).isEmpty()) graph.nodes.maxOfOrNull { length(it.key) } ?: 0 else null,
        cycles = cycles.size,
    )
}

/**
 * A node of a closure with the path that brings it in: keys from a node of the start to this node. A node of the
 * start has the path of itself alone.
 */
@Serializable
public data class ClosureNode(val node: ObjectSummary, val path: List<String>)

/**
 * The result of `object.impact` (`snark impact`) and `object.basis` (`snark basis`): nodes of the closure in
 * document order.
 *
 * @param from keys the closure starts from
 * @param linkTypes types of the links followed
 */
@Serializable
public data class ObjectClosure(val from: List<String>, val linkTypes: List<String>, val nodes: List<ClosureNode>)

/** @param stats add the statistics of the graph */
@Serializable
public data class GraphInput(val stats: Boolean = false)

/** @param keys keys or addresses of the changed nodes, Δ */
@Serializable
public data class ImpactInput(val keys: List<String>)

/**
 * @param key key or address of the node
 * @param evidenceOnly follow only `derived-from` and `transcludes` links: what the node is made from, not what it
 * refers to or how it is laid out
 */
@Serializable
public data class BasisInput(val key: String, val evidenceOnly: Boolean = false)

/** Every type of link of the research object. */
public val ALL_LINK_TYPES: List<String> = listOf(
    ResearchObject.TRANSCLUDES, ResearchObject.PART_OF, ResearchObject.REFERS_TO, ResearchObject.CITES,
    ResearchObject.DERIVED_FROM, ResearchObject.LAYERED_BY,
)

/** Links of evidence: what a node is made from. */
public val EVIDENCE_LINK_TYPES: List<String> = listOf(ResearchObject.TRANSCLUDES, ResearchObject.DERIVED_FROM)

/**
 * The closure of [from] over links of [types]: forwards (to the targets) for the basis of a node, backwards (to
 * the nodes that depend on a node) for the impact of an edit. Each node comes with a shortest path from [from].
 */
public fun ResearchObject.closure(from: List<String>, types: Collection<String>, forwards: Boolean): ObjectClosure {
    from.forEach { if (get(it) == null) throw UnknownObjectException(it) }
    // edges of the walk: from a node to the nodes the walk reaches from it, in document order
    val next: Map<String, List<String>> = if (forwards) {
        nodes.associate { node -> node.key to node.links.filter { it.type in types }.map { it.target } }
    } else {
        nodes.flatMap { node -> node.links.filter { it.type in types }.map { it.target to node.key } }
            .groupBy({ it.first }, { it.second })
    }
    val paths = LinkedHashMap<String, List<String>>()
    val queue = ArrayDeque<String>()
    from.distinct().forEach { paths[it] = listOf(it); queue.add(it) }
    while (queue.isNotEmpty()) {
        val key = queue.removeFirst()
        next[key].orEmpty().forEach { target ->
            if (target !in paths) {
                paths[target] = paths.getValue(key) + target
                queue.add(target)
            }
        }
    }
    return ObjectClosure(
        from.distinct(), types.toList(),
        nodes.filter { it.key in paths }.map { ClosureNode(it.summary(), paths.getValue(it.key)) },
    )
}

/** ↑Δ: the nodes that an edit of [changed] may change, over every type of link. */
public fun ResearchObject.impact(changed: List<String>): ObjectClosure = closure(changed, ALL_LINK_TYPES, forwards = false)

/** ↓n: the nodes that [key] stands on; with [evidenceOnly] only over `derived-from` and `transcludes` links. */
public fun ResearchObject.basis(key: String, evidenceOnly: Boolean = false): ObjectClosure =
    closure(listOf(key), if (evidenceOnly) EVIDENCE_LINK_TYPES else ALL_LINK_TYPES, forwards = true)

/** The graph in the DOT language of Graphviz: a node is labelled with its key and type, an edge with its link type. */
public fun ObjectGraph.toDot(): String = buildString {
    fun quote(text: String) = "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    append("digraph ").append(quote(address)).append(" {\n")
    append("  node [shape=box];\n")
    nodes.forEach { node -> append("  ").append(quote(node.key)).append(" [label=").append(quote("${node.key}\\n${node.type}")).append("];\n") }
    nodes.forEach { node ->
        node.links.forEach { link ->
            append("  ").append(quote(node.key)).append(" -> ").append(quote(link.target))
                .append(" [label=").append(quote(link.type)).append("];\n")
        }
    }
    append("}\n")
}

private const val GRAPH_SCOPE = "package.read"

private inline fun <reified I, reified O> graphOperation(
    id: String, toolName: String, effect: Effect, title: String, crossinline body: suspend OperationContext.(I) -> O,
): Operation<I, O> = object : Operation<I, O> {
    override val id = id
    override val toolName = toolName
    override val title = title
    override val effect = effect
    override val scope = GRAPH_SCOPE
    override val inputSerializer: KSerializer<I> = serializer()
    override val outputSerializer: KSerializer<O> = serializer()
    override suspend fun invoke(context: OperationContext, input: I): O = context.body(input)
}

/**
 * Operations over the derivation graph: `object.graph`, `object.impact` and `object.basis`. All of them need the
 * right `package.read`.
 *
 * @param context the context that renders the package
 */
public fun graphOperations(context: Context): List<Operation<*, *>> = listOf(
    graphOperation<GraphInput, ObjectGraph>(
        "object.graph", "get_graph", Effect.READ,
        "The research object as a graph: every node with its links (transcludes, part-of, refers-to, cites, " +
                "derived-from, layered-by). A link is stored at the node that depends on its target. With stats, " +
                "also the counts of nodes and links and the sizes N, d, L."
    ) { input ->
        val graph = researchObject(context)
        ObjectGraph(address(), graph.nodes, graph.diagnostics.map { it.toData() }, if (input.stats) graphStats(pkg, graph) else null)
    },
    graphOperation<ImpactInput, ObjectClosure>(
        "object.impact", "find_impact", Effect.DERIVE,
        "What an edit of the given nodes may change: the nodes that depend on them over any link, each with the " +
                "path that brings it in."
    ) { input ->
        require(input.keys.isNotEmpty()) { "Give the keys of the changed nodes." }
        researchObject(context).impact(input.keys.map { keyOf(it) })
    },
    graphOperation<BasisInput, ObjectClosure>(
        "object.basis", "find_basis", Effect.READ,
        "What a node stands on: the nodes it depends on, each with its path; with evidenceOnly only what it is " +
                "made from (derived-from and transcludes links)."
    ) { input ->
        researchObject(context).basis(keyOf(input.key), input.evidenceOnly)
    },
)
