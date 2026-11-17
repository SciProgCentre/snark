package space.kscience.snark.agents

import space.kscience.dataforge.context.Context
import space.kscience.dataforge.meta.Meta
import space.kscience.dataforge.meta.put
import space.kscience.snark.check.SnarkCheck
import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.math.SnarkMath
import java.nio.file.Path
import kotlin.io.path.Path

// LLM generated code: the DataForge context of the snark command line (R0-10 T1; in snark-agents since R0-11 T5, so that the Gradle plugin shares it)

/**
 * The directory of SNARK files of the user: `SNARK_HOME`, or `.snark` in the home directory. External tools that
 * SNARK installs itself (Pandoc) are kept in its `tools` directory, not in the package.
 */
public fun snarkHome(): Path =
    System.getenv("SNARK_HOME")?.takeIf { it.isNotBlank() }?.let { Path(it) }
        ?: Path(System.getProperty("user.home"), ".snark")

/**
 * Creates a DataForge context with the SNARK plugins a package build needs: pages ([SnarkHtml]), citations
 * ([SnarkCite]), formulas and diagrams ([SnarkMath]) the check catalog ([SnarkCheck]) and the operation catalog
 * ([SnarkAgents]). PDF and JATS are written by `package.build` from the rendered document and need no plugin.
 *
 * Pandoc is taken from the `PATH`, or from `tools/pandoc` of [home], where it is downloaded when it is missing;
 * `mmdc` is taken from the `PATH`.
 *
 * Every call gives a new context, so a closed one is never handed out again (DataForge reuses a named child context
 * of `Global` and does not forget it when it is closed): a Gradle daemon runs the tasks many times in one process.
 */
public fun snarkContext(home: Path = snarkHome()): Context = Context {
    plugin(SnarkHtml)
    plugin(SnarkCite)
    plugin(SnarkMath, Meta {
        "pandoc" put home.resolve("tools/pandoc").toAbsolutePath().toString()
    })
    plugin(SnarkCheck)
    // the operation catalog that the commands call
    plugin(SnarkAgents)
}
