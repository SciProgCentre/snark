package space.kscience.snark.agents

import space.kscience.dataforge.meta.Meta
import space.kscience.snark.check.CheckContext
import space.kscience.snark.check.PackageCheck
import space.kscience.snark.html.document.Diagnostic
import space.kscience.snark.html.document.Location
import space.kscience.snark.html.document.Severity

// LLM generated code: the check of cycles in the derivation graph (R1-12 T6)

/** Links that make a node out of others: a cycle over them means that a node is made from itself. */
public val DERIVATION_LINK_TYPES: List<String> =
    listOf(ResearchObject.DERIVED_FROM, ResearchObject.TRANSCLUDES, ResearchObject.LAYERED_BY)

/**
 * Cycles of the graph over links of [types], each as the keys of its nodes with the first one repeated at the end.
 * One cycle is given for each link that closes a cycle in a depth-first walk in document order, so a graph has no
 * cycles exactly when the list is empty.
 */
public fun ResearchObject.cycles(types: Collection<String> = DERIVATION_LINK_TYPES): List<List<String>> {
    val next = nodes.associate { node -> node.key to node.links.filter { it.type in types }.map { it.target } }
    val done = HashSet<String>()
    val stack = ArrayList<String>()
    val onStack = HashSet<String>()
    val cycles = mutableListOf<List<String>>()
    fun visit(key: String) {
        stack += key
        onStack += key
        next[key].orEmpty().forEach { target ->
            when {
                target in onStack -> cycles += stack.subList(stack.indexOf(target), stack.size) + target
                target !in done -> visit(target)
            }
        }
        stack.removeLast()
        onStack -= key
        done += key
    }
    nodes.forEach { if (it.key !in done) visit(it.key) }
    return cycles
}

/**
 * `graph.cycle`: a node of the research object is derived from itself over `derived-from`, `transcludes` and
 * `layered-by` links. `refers-to` links are not followed: two sections may refer to each other.
 */
public object GraphCycleCheck : PackageCheck {
    override val id: String = "graph.cycle"
    override val group: String = "structure"
    override val network: Boolean = false

    override suspend fun run(context: CheckContext, config: Meta): List<Diagnostic> {
        val graph = ResearchObject.build(context.pkg, context.profile, context.document)
        return graph.cycles().map { cycle ->
            Diagnostic(
                id, Severity.ERROR,
                "The node '${cycle.first()}' is derived from itself: ${cycle.joinToString(" -> ")}.",
                graph[cycle.first()]?.fragment?.let { Location(it) },
                "Remove one of the links of the cycle: `derivedFrom` of a fragment or `data-derived-from` of a figure.",
            )
        }
    }
}

/** The checks of this module, added to the check catalog by [SnarkAgents]. */
public val graphChecks: List<PackageCheck> = listOf(GraphCycleCheck)
