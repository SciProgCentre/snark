package space.kscience.snark.cli

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.default
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import space.kscience.snark.agents.BasisInput
import space.kscience.snark.agents.GraphInput
import space.kscience.snark.agents.GraphStats
import space.kscience.snark.agents.ImpactInput
import space.kscience.snark.agents.ObjectClosure
import space.kscience.snark.agents.ObjectGraph
import space.kscience.snark.agents.toDot
import java.nio.file.Path
import kotlin.io.path.Path

// LLM generated code: the commands of the derivation graph, `snark graph`, `snark impact`, `snark basis` (R1-12 T5)

private const val READ_SCOPE = "package.read"

/**
 * `snark graph [DIR] [--dot] [--stats] [--json]`: the operation `object.graph`. With `--stats` only the
 * statistics are printed; with `--json` as the `stats` object of the graph document.
 */
internal class GraphCommand(private val terminal: Terminal) : CliktCommand(name = "graph") {
    val directory: Path by argument("DIR", help = "The package directory").path().default(Path("."))
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val events: Path? by option("--events", help = "The event log, .snark/events.jsonl of the package by default").path()
    val dot: Boolean by option("--dot", help = "Print the graph in the DOT language of Graphviz").flag()
    val stats: Boolean by option("--stats", help = "Print the counts of nodes and links and the sizes N, d, L").flag()
    val json: Boolean by option("--json", help = "Print one JSON document to stdout; messages go to stderr").flag()

    override fun help(context: Context): String =
        "Print the research object as a graph: nodes and the links each of them depends on."

    override fun run() {
        val session = PackageSession(terminal, directory, profile, setOf(READ_SCOPE), events)
        val graph = session.run("object.graph", GraphInput(stats), GraphInput.serializer(), ObjectGraph.serializer())
        graph.diagnostics.forEach { session.report(it.severity, it.code, it.message, it.fragment, it.line, it.hint) }
        val numbers = graph.stats
        when {
            numbers != null && json -> terminal.out(cliJson.encodeToString(GraphStats.serializer(), numbers) + "\n")
            numbers != null -> {
                terminal.out("N = ${numbers.N}, d = ${numbers.d}, L = ${numbers.L ?: "none (a cycle)"}, cycles = ${numbers.cycles}\n")
                numbers.nodes.forEach { (type, count) -> terminal.out("  nodes $type: $count\n") }
                numbers.links.forEach { (type, count) -> terminal.out("  links $type: $count\n") }
            }
            json -> terminal.out(cliJson.encodeToString(ObjectGraph.serializer(), graph) + "\n")
            dot -> terminal.out(graph.toDot())
            else -> graph.nodes.forEach { node ->
                terminal.out("${node.key} (${node.type})\n")
                node.links.forEach { terminal.out("  ${it.type} ${it.target}\n") }
            }
        }
    }
}

/** Prints the nodes of a closure, one per line with the path that brings it in, or the JSON document. */
private fun Terminal.printClosure(closure: ObjectClosure, json: Boolean) {
    if (json) out(cliJson.encodeToString(ObjectClosure.serializer(), closure) + "\n")
    else closure.nodes.forEach { out("${it.node.key} (${it.node.type})  ${it.path.joinToString(" -> ")}\n") }
}

/** `snark impact <key>… [--dir DIR] [--json]`: the operation `object.impact`. */
internal class ImpactCommand(private val terminal: Terminal) : CliktCommand(name = "impact") {
    val keys: List<String> by argument("KEY", help = "Keys or addresses of the changed nodes").multiple(required = true)
    val directory: Path by option("--dir", help = "The package directory").path().default(Path("."))
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val events: Path? by option("--events", help = "The event log, .snark/events.jsonl of the package by default").path()
    val json: Boolean by option("--json", help = "Print one JSON document to stdout; messages go to stderr").flag()

    override fun help(context: Context): String = "Print what an edit of the given nodes may change, with the paths."

    override fun run() {
        val session = PackageSession(terminal, directory, profile, setOf(READ_SCOPE), events)
        terminal.printClosure(session.run("object.impact", ImpactInput(keys), ImpactInput.serializer(), ObjectClosure.serializer()), json)
    }
}

/** `snark basis <key> [--dir DIR] [--evidence-only] [--json]`: the operation `object.basis`. */
internal class BasisCommand(private val terminal: Terminal) : CliktCommand(name = "basis") {
    val key: String by argument("KEY", help = "Key or address of the node")
    val directory: Path by option("--dir", help = "The package directory").path().default(Path("."))
    val profile: Path? by option("--profile", help = "The journal profile directory").path()
    val events: Path? by option("--events", help = "The event log, .snark/events.jsonl of the package by default").path()
    val evidenceOnly: Boolean by option("--evidence-only", help = "Follow only derived-from and transcludes links").flag()
    val json: Boolean by option("--json", help = "Print one JSON document to stdout; messages go to stderr").flag()

    override fun help(context: Context): String = "Print what a node stands on, with the paths."

    override fun run() {
        val session = PackageSession(terminal, directory, profile, setOf(READ_SCOPE), events)
        terminal.printClosure(session.run("object.basis", BasisInput(key, evidenceOnly), BasisInput.serializer(), ObjectClosure.serializer()), json)
    }
}
