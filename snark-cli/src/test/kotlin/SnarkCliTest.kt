package space.kscience.snark.cli

import space.kscience.snark.cite.SnarkCite
import space.kscience.snark.html.SnarkHtml
import space.kscience.snark.math.SnarkMath
import space.kscience.snark.check.SnarkCheck
import space.kscience.dataforge.context.PluginTag
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// LLM generated code: tests of the snark command line (R0-10 T1)
class SnarkCliTest {

    private fun run(vararg args: String): Triple<Int, String, String> {
        val out = StringBuilder()
        val err = StringBuilder()
        val code = runSnark(args.toList(), { out.append(it) }, { err.append(it) })
        return Triple(code, out.toString(), err.toString())
    }

    @Test
    fun versionHelpAndWrongArguments() {
        val (code, out) = run("--version")
        assertEquals(ExitCode.OK, code)
        assertTrue(SNARK_VERSION.isNotEmpty() && out.trim() == "snark version $SNARK_VERSION", out)

        assertEquals(ExitCode.OK, run("--help").first)
        assertTrue("--version" in run("--help").second)

        val (wrong, _, error) = run("--no-such-option")
        assertEquals(ExitCode.USAGE, wrong)
        assertTrue("--no-such-option" in error, error)
    }

    @Test
    fun theContextHasThePluginsOfAPackageBuild() {
        val context = snarkContext(Path("build/snark-home"))
        listOf(SnarkHtml.tag, SnarkCite.tag, SnarkMath.tag, SnarkCheck.tag).forEach { tag: PluginTag ->
            assertTrue(context.plugins.find(true) { it.tag == tag } != null, "plugin ${tag.name}")
        }
    }
}
